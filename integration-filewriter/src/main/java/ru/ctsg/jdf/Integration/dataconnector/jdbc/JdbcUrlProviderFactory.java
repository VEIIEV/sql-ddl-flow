package ru.ctsg.jdf.Integration.dataconnector.jdbc;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;
import ru.ctsg.jdf.Integration.dataconnector.DbType;

@Service("jdbcUrlProviderFactory")
public class JdbcUrlProviderFactory {

    @Autowired
    private ApplicationContext applicationContext;

    public JdbcUrlProvider getJdbcUrlProvider(DbType dbType) {
        return applicationContext.getBean("tdm_jdbcUrlProvider_" + dbType.name().toLowerCase(), JdbcUrlProvider.class);
    }
}
