package ru.ctsg.jdf.Integration;

import org.springframework.integration.splitter.AbstractMessageSplitter;
import org.springframework.integration.support.MessageBuilder;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
class StreamingSqlFileSplitter extends AbstractMessageSplitter {

    private static final Pattern DDL_PATTERN = Pattern.compile(
            "\\b(CREATE|ALTER|DROP|TRUNCATE|RENAME|COMMENT)\\b",
            Pattern.CASE_INSENSITIVE
    );

    @Override
    @SuppressWarnings("unchecked")
    protected Object splitMessage(Message<?> message) {
        Object payload = message.getPayload();
        if (!(payload instanceof File file)) {
            throw new IllegalArgumentException("Expected File payload, but got: " + payload);
        }

        MessageHeaders originalHeaders = message.getHeaders();

        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)
            );

            return (Iterable<Message<String>>) () ->
                    new SqlCommandIterator(reader, originalHeaders, file.getName());
        } catch (IOException e) {
            throw new UncheckedIOException("Error opening SQL file: " + file, e);
        }
    }

    private static final class SqlCommandIterator implements Iterator<Message<String>> {

        private final BufferedReader reader;
        private final MessageHeaders originalHeaders;
        private final String fileName;

        private final StringBuilder currentCommand = new StringBuilder();
        private String nextCommand;
        private boolean finished = false;
        private boolean inCommand = false;


        SqlCommandIterator(BufferedReader reader, MessageHeaders originalHeaders, String fileName) {
            this.reader = reader;
            this.originalHeaders = originalHeaders;
            this.fileName = fileName;
            loadNext();
        }

        @Override
        public boolean hasNext() {
            return nextCommand != null;
        }

        @Override
        public Message<String> next() {
            if (nextCommand == null) {
                throw new NoSuchElementException();
            }
            String commandToReturn = nextCommand;
            loadNext();
            return MessageBuilder.withPayload(commandToReturn)
                    .copyHeaders(originalHeaders)
                    .setHeaderIfAbsent("sqlFileName", fileName)
                    .build();
        }

        private void loadNext() {
            if (finished) {
                nextCommand = null;
                return;
            }

            try {
                String line;
                while ((line = reader.readLine()) != null) {


                    // вырезаем однострочные комментарии
                    line = line
                            .replaceAll("(?i)\\s*TRANSITION\\s*\\([^)]*\\)", "")
                            .replaceAll("--.*$", "")
                            .replaceAll("IBS", "C##IBS")
                            .replaceAll("SERV_USERS", "C##SERV_USERS")
                            .replaceAll("T_USR", "USERS").trim();
                    if (line.isEmpty()) {
                        continue;
                    }

                    if (line.charAt(line.length() - 1) == '/') {
                        line = line.replaceAll("/", ";");
                    }

                    if (!inCommand) {
                        // ещё не начали команду – ищем начало по DDL_PATTERN
                        Matcher matcher = DDL_PATTERN.matcher(line);
                        if (!matcher.lookingAt()) {
                            // строка не DDL – пропускаем
                            continue;
                        }
                        inCommand = true;
                    }

                    // здесь мы внутри команды
                    currentCommand.append(line).append('\n');

                    // ищем конец команды по ';'
                    int semicolonIndex = line.indexOf(';');
                    if (semicolonIndex == line.length() - 1) {
                        // считаем, что команда закончилась на первой ';'
                        String command = currentCommand.toString().trim();
                        currentCommand.setLength(0);
                        inCommand = false;

                        if (!command.isEmpty()) {
                            nextCommand = command;
                            return;
                        }
                    }
                }

                // EOF
                closeReader();
                finished = true;

                // если файл закончился, но буфер непустой – отдаём остаток как последнюю команду
                if (currentCommand.length() > 0) {
                    nextCommand = currentCommand.toString().trim();
                    currentCommand.setLength(0);
                } else {
                    nextCommand = null;
                }
            } catch (IOException e) {
                closeReader();
                finished = true;
                throw new UncheckedIOException("Error reading SQL file: " + fileName, e);
            }
        }

        private void closeReader() {
            try {
                reader.close();
            } catch (IOException ignored) {
            }
        }
    }
}