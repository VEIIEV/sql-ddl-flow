--
-- PostgreSQL database dump
--

-- Dumped from database version 10.18
-- Dumped by pg_dump version 10.18

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: isfront; Type: SCHEMA; Schema: -; Owner: isfront
--

CREATE SCHEMA isfront;


ALTER SCHEMA isfront OWNER TO isfront;

--
-- Name: isfront_audit; Type: SCHEMA; Schema: -; Owner: isfront_audit
--

CREATE SCHEMA isfront_audit;


ALTER SCHEMA isfront_audit OWNER TO isfront_audit;

--
-- Name: system_postgres_exporter; Type: SCHEMA; Schema: -; Owner: postgres
--

CREATE SCHEMA system_postgres_exporter;


ALTER SCHEMA system_postgres_exporter OWNER TO postgres;

--
-- Name: plpgsql; Type: EXTENSION; Schema: -; Owner:
--

CREATE EXTENSION IF NOT EXISTS plpgsql WITH SCHEMA pg_catalog;


--
-- Name: EXTENSION plpgsql; Type: COMMENT; Schema: -; Owner:
--

COMMENT ON EXTENSION plpgsql IS 'PL/pgSQL procedural language';


--
-- Name: adminpack; Type: EXTENSION; Schema: -; Owner:
--

CREATE EXTENSION IF NOT EXISTS adminpack WITH SCHEMA pg_catalog;


--
-- Name: EXTENSION adminpack; Type: COMMENT; Schema: -; Owner:
--

COMMENT ON EXTENSION adminpack IS 'administrative functions for PostgreSQL';


--
-- Name: dblink; Type: EXTENSION; Schema: -; Owner:
--

CREATE EXTENSION IF NOT EXISTS dblink WITH SCHEMA public;


--
-- Name: EXTENSION dblink; Type: COMMENT; Schema: -; Owner:
--

COMMENT ON EXTENSION dblink IS 'connect to other PostgreSQL databases from within a database';


--
-- Name: pg_stat_statements; Type: EXTENSION; Schema: -; Owner:
--

CREATE EXTENSION IF NOT EXISTS pg_stat_statements WITH SCHEMA public;


--
-- Name: EXTENSION pg_stat_statements; Type: COMMENT; Schema: -; Owner:
--

COMMENT ON EXTENSION pg_stat_statements IS 'track execution statistics of all SQL statements executed';


--
-- Name: postgres_fdw; Type: EXTENSION; Schema: -; Owner:
--

CREATE EXTENSION IF NOT EXISTS postgres_fdw WITH SCHEMA public;


--
-- Name: EXTENSION postgres_fdw; Type: COMMENT; Schema: -; Owner:
--

COMMENT ON EXTENSION postgres_fdw IS 'foreign-data wrapper for remote PostgreSQL servers';


--
-- Name: additionspair; Type: TYPE; Schema: isfront; Owner: ibankdba
--

CREATE TYPE isfront.additionspair AS (
                                         k character varying,
                                         v jsonb
                                     );


ALTER TYPE isfront.additionspair OWNER TO ibankdba;

--
-- Name: assemble_attach_parts(bigint); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.assemble_attach_parts(attach_id bigint) RETURNS void
    LANGUAGE plpgsql
    SET search_path TO 'isfront'
AS $$
DECLARE
    part record;
    full_content bytea := E''::bytea;
BEGIN
    FOR part IN (SELECT content
                 FROM custom_document_attach_part
                 WHERE attachment_id=attach_id
                 ORDER BY number) LOOP
            full_content = full_content || part.content;
        END LOOP;

    UPDATE
        custom_document_attach
    SET
        attachment_info_content=full_content
    WHERE
        id=attach_id;

    DELETE FROM
        custom_document_attach_part
    WHERE
        attachment_id=attach_id;
END;
$$;


ALTER FUNCTION isfront.assemble_attach_parts(attach_id bigint) OWNER TO isfront;

--
-- Name: change_customer_on_products_and_docs(bigint, bigint, text); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.change_customer_on_products_and_docs(old_cust_id bigint, new_cust_id bigint, reason text) RETURNS TABLE(entity character varying, count integer)
    LANGUAGE plpgsql
    SET search_path TO 'isfront'
AS $_$
DECLARE
    tables_for_update VARCHAR[] := '{customer_card, deposit, loan, account_transaction, inpayment, card_transaction, payment_order, custom_document, insurance_policy}';
    t VARCHAR;
    updated_count INT;
    need_to_log boolean := false;
BEGIN

    FOREACH t in ARRAY tables_for_update
        LOOP
            EXECUTE FORMAT('UPDATE %I SET customer_id = $1 WHERE customer_id = $2', t) USING new_cust_id, old_cust_id;
            GET DIAGNOSTICS updated_count = ROW_COUNT;
            IF NOT need_to_log AND updated_count > 0 THEN
                need_to_log := true;
            END IF;
            RETURN QUERY SELECT t, updated_count;
        END LOOP;

    -- Меняем у шаблонов платежей группу в случае если группа уже существует
    WITH old_ptg AS
             (SELECT id,
                     name
              FROM payment_template_group
              WHERE customer_id = old_cust_id
                AND deleted IS NOT TRUE),
         ptg_upd AS
             (SELECT ptg.id AS new_id,
                     old_ptg.id AS old_id
              FROM payment_template_group ptg,
                   old_ptg
              WHERE ptg."name" = old_ptg."name"
                AND ptg.customer_id = new_cust_id
                AND ptg.deleted IS NOT TRUE)
    UPDATE payment_template
    SET payment_template_group_id = ptg_upd.new_id
    FROM ptg_upd
    WHERE payment_template_group_id = ptg_upd.old_id;
    GET DIAGNOSTICS updated_count = ROW_COUNT;
    IF NOT need_to_log AND updated_count > 0 THEN
        need_to_log := true;
    END IF;
    RETURN QUERY SELECT 'payment_template'::varchar, updated_count;

    -- Меняем клиента у группы шаблонов в случае если группы нет
    UPDATE payment_template_group ptg
    SET customer_id = new_cust_id
    WHERE ptg.customer_id = old_cust_id
      AND ptg.deleted IS NOT TRUE
      AND NOT EXISTS
        (SELECT 1
         FROM payment_template_group
         WHERE customer_id = new_cust_id
           AND name = ptg."name"
           AND deleted IS NOT TRUE);
    GET DIAGNOSTICS updated_count = ROW_COUNT;
    IF NOT need_to_log AND updated_count > 0 THEN
        need_to_log := true;
    END IF;
    RETURN QUERY SELECT 'payment_template_group'::varchar, updated_count;

    DELETE FROM user_contact WHERE user_id IN (
        SELECT user_id FROM customers_relation WHERE customer_id=old_cust_id AND direct_relation=true);
    GET DIAGNOSTICS updated_count = ROW_COUNT;
    IF NOT need_to_log AND updated_count > 0 THEN
        need_to_log := true;
    END IF;
    RETURN QUERY SELECT 'user_contact'::varchar, updated_count;

    IF need_to_log THEN
        INSERT INTO merged_customer_log(id, old_customer_id, new_customer_id, merged_at, reason)
        VALUES(NEXTVAL('hibernate_sequence'), old_cust_id, new_cust_id, NOW() AT TIME ZONE 'utc', reason);
    END IF;

    UPDATE customer c set dbo_blocked = true where c.id = old_cust_id;

END $_$;


ALTER FUNCTION isfront.change_customer_on_products_and_docs(old_cust_id bigint, new_cust_id bigint, reason text) OWNER TO isfront;

--
-- Name: custom_document_attach_status_trigger_function(); Type: FUNCTION; Schema: isfront; Owner: ibankdba
--

CREATE FUNCTION isfront.custom_document_attach_status_trigger_function() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.attachment_info_content_status IS NULL OR NEW.attachment_info_content_status = '' THEN
        NEW.attachment_info_content_status := 'error';
    END IF;
    RETURN NEW;
END;
$$;


ALTER FUNCTION isfront.custom_document_attach_status_trigger_function() OWNER TO ibankdba;

--
-- Name: determine_po_direction(bigint, character varying, character varying, character varying); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.determine_po_direction(cust_id bigint, spot character varying, payer_card character varying, payee_card character varying) RETURNS character varying
    LANGUAGE plpgsql STABLE
    SET search_path TO 'isfront'
AS $$
declare
    payer_card_id   bigint;
    payee_card_id   bigint;
    payer_card_type VARCHAR(8);
    payee_card_type VARCHAR(8);
begin
    case spot
        when 'transfer_rub' then return 'internal';
        when 'transfer_currency' then return 'internal';
        when 'p2p' then
            begin
                if payer_card similar to '[0-9]+' then
                    payer_card_id = payer_card::bigint;
                    select "type" into payer_card_type from customer_card cc where cc.id = payer_card_id and cc.customer_id = cust_id;
                end if;
                if payee_card similar to '[0-9]+' then
                    payee_card_id = payee_card::bigint;
                    select "type" into payee_card_type from customer_card cc where cc.id = payee_card_id and cc.customer_id = cust_id;
                end if;

                case
                    when (payer_card_id is null and payee_card_id is null) then return 'external';
                    when (payer_card_type = 'own' and payee_card_type = 'own') then return 'internal';
                    when (payer_card_type = 'own') then return 'debit';
                    when (payee_card_type = 'own') then return 'credit';
                    else return 'external';
                    end case;
            end;
        else return 'debit';
        end case;
END
$$;


ALTER FUNCTION isfront.determine_po_direction(cust_id bigint, spot character varying, payer_card character varying, payee_card character varying) OWNER TO isfront;

--
-- Name: determine_product_desc(bigint, character varying); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.determine_product_desc(cust_id bigint, acc_number character varying) RETURNS character varying
    LANGUAGE plpgsql STABLE
    SET search_path TO 'isfront'
AS $$
DECLARE
    acc_type            VARCHAR(32);
    acc_name            VARCHAR(255);
    dep_product_name    VARCHAR(255);
    dep_name            VARCHAR(255);
BEGIN
    SELECT a.account_type, a.name INTO acc_type, acc_name
    FROM account a
    WHERE a.customer_id = cust_id AND a.account_number = acc_number LIMIT 1;

    IF acc_type = 'deposit' THEN
        SELECT d.product_name, d.deposit_name INTO dep_product_name, dep_name
        FROM deposit d
        WHERE d.customer_id = cust_id AND d.account = acc_number AND d.deposit_state != 'pending' LIMIT 1;

        IF dep_name IS NOT NULL THEN
            RETURN dep_name;
        ELSE
            IF dep_product_name IS NOT NULL THEN
                RETURN dep_product_name;
            ELSE
                RETURN acc_name;
            END IF;
        END IF;
    END IF;

    RETURN acc_name;
END
$$;


ALTER FUNCTION isfront.determine_product_desc(cust_id bigint, acc_number character varying) OWNER TO isfront;

--
-- Name: get_currency_by_code(character varying); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.get_currency_by_code(cur_digit_code character varying) RETURNS character varying
    LANGUAGE plpgsql
    SET search_path TO 'isfront'
AS $$
DECLARE
    res VARCHAR(3);
BEGIN
    SELECT three_letters_code INTO res FROM currency WHERE digit_code = cur_digit_code;
    RETURN res;
END
$$;


ALTER FUNCTION isfront.get_currency_by_code(cur_digit_code character varying) OWNER TO isfront;

--
-- Name: icon_code_for_bank_bic(character varying); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.icon_code_for_bank_bic(bank_bic character varying) RETURNS character varying
    LANGUAGE plpgsql STABLE
    SET search_path TO 'isfront'
AS $$
DECLARE
    res CHARACTER VARYING;
BEGIN
    SELECT coalesce(icon_code_from_icon_info((SELECT icon_info_id
                                              FROM bank_data bd
                                              WHERE bd.bic = bi.bic)),
                    icon_code_from_icon_info((SELECT icon_info_id
                                              FROM bank_data bd
                                              WHERE bd.bic = bi.parent_bic))) INTO res
    FROM bank_info bi
    WHERE bi.bic = bank_bic;

    RETURN res;
END
$$;


ALTER FUNCTION isfront.icon_code_for_bank_bic(bank_bic character varying) OWNER TO isfront;

--
-- Name: icon_code_for_category(character varying); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.icon_code_for_category(category_code character varying) RETURNS character varying
    LANGUAGE plpgsql STABLE
    SET search_path TO 'isfront'
AS $$
DECLARE
    res CHARACTER VARYING;
BEGIN
    SELECT
        (SELECT id || 'v' || "version"
         FROM icon i
         WHERE i.id = oc.icon_id
             FETCH FIRST ROW ONLY) INTO res
    FROM operation_category oc
    WHERE oc.internal_code = category_code;

    RETURN res;
END
$$;


ALTER FUNCTION isfront.icon_code_for_category(category_code character varying) OWNER TO isfront;

--
-- Name: icon_code_from_icon_info(bigint); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.icon_code_from_icon_info(info_id bigint) RETURNS character varying
    LANGUAGE plpgsql STABLE
    SET search_path TO 'isfront'
AS $$
DECLARE
    res CHARACTER VARYING;
BEGIN
    SELECT (id || 'v' || "version") INTO res
    FROM icon i
    WHERE i.icon_info_id = info_id
        FETCH FIRST ROW ONLY;

    RETURN res;
END
$$;


ALTER FUNCTION isfront.icon_code_from_icon_info(info_id bigint) OWNER TO isfront;

--
-- Name: iscustomerhasdealing(bigint, character varying); Type: FUNCTION; Schema: isfront; Owner: ibankdba
--

CREATE FUNCTION isfront.iscustomerhasdealing(customer_id bigint, dealing_code character varying) RETURNS boolean
    LANGUAGE plpgsql IMMUTABLE
AS $_$
declare result boolean;
begin
    select exists(
        select 1 from customer_dealing cd
                          join dealing on cd.dealing_id = dealing.id
        where cd.customer_id = $1
          and dealing.code = $2) into result;

    return result;
end;
$_$;


ALTER FUNCTION isfront.iscustomerhasdealing(customer_id bigint, dealing_code character varying) OWNER TO ibankdba;

--
-- Name: safe_json(text); Type: FUNCTION; Schema: isfront; Owner: isfront
--

CREATE FUNCTION isfront.safe_json(value text) RETURNS json
    LANGUAGE plpgsql
    SET search_path TO 'isfront'
AS $$
BEGIN
    IF value IS NULL THEN
        RETURN '{}'::json;
    END IF;
    BEGIN
        RETURN value::json;
    EXCEPTION WHEN others THEN
        RETURN '{}'::json;
    END;
END;

$$;


ALTER FUNCTION isfront.safe_json(value text) OWNER TO isfront;

--
-- Name: get_pg_stat_activity(); Type: FUNCTION; Schema: public; Owner: postgres
--

CREATE FUNCTION public.get_pg_stat_activity() RETURNS SETOF pg_stat_activity
    LANGUAGE sql SECURITY DEFINER
AS $$ SELECT * FROM pg_catalog.pg_stat_activity; $$;


ALTER FUNCTION public.get_pg_stat_activity() OWNER TO postgres;

--
-- Name: get_pg_stat_replication(); Type: FUNCTION; Schema: public; Owner: postgres
--

CREATE FUNCTION public.get_pg_stat_replication() RETURNS SETOF pg_stat_replication
    LANGUAGE sql SECURITY DEFINER
AS $$ SELECT * FROM pg_catalog.pg_stat_replication; $$;


ALTER FUNCTION public.get_pg_stat_replication() OWNER TO postgres;

--
-- Name: get_pg_stat_statements(); Type: FUNCTION; Schema: public; Owner: postgres
--

CREATE FUNCTION public.get_pg_stat_statements() RETURNS SETOF public.pg_stat_statements
    LANGUAGE sql SECURITY DEFINER
AS $$ SELECT * FROM public.pg_stat_statements; $$;


ALTER FUNCTION public.get_pg_stat_statements() OWNER TO postgres;

--
-- Name: jumbledb_x_ext_list18_0_2(character varying); Type: FUNCTION; Schema: public; Owner: brl
--

CREATE FUNCTION public.jumbledb_x_ext_list18_0_2(valuetoscramble character varying) RETURNS character varying
    LANGUAGE plpgsql
AS $$
DECLARE
    scrambledValue VARCHAR(1024);
    tempValue VARCHAR(1024);
    recordIndex INT;
    errorMessage VARCHAR(500);
BEGIN
    IF valueToScramble IS NULL OR TRIM(valueToScramble) = '' THEN RETURN valueToScramble; END IF;
    scrambledValue = '';
    recordIndex = FLOOR(1 + RANDOM() * 6680);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list18_0_2_0 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    tempValue = ' ';
    scrambledValue = scrambledValue || tempValue;
    recordIndex = FLOOR(1 + RANDOM() * 4261);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list18_0_2_1 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    tempValue = ' ';
    scrambledValue = scrambledValue || tempValue;
    recordIndex = FLOOR(1 + RANDOM() * 129);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list18_0_2_2 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    IF LENGTH(scrambledValue) > 255
    THEN
        scrambledValue = SUBSTR(scrambledValue, 1, 255);
    END IF;
    RETURN scrambledValue;
END;
$$;


ALTER FUNCTION public.jumbledb_x_ext_list18_0_2(valuetoscramble character varying) OWNER TO brl;

--
-- Name: jumbledb_x_ext_list24_0_2(character varying); Type: FUNCTION; Schema: public; Owner: brl
--

CREATE FUNCTION public.jumbledb_x_ext_list24_0_2(valuetoscramble character varying) RETURNS character varying
    LANGUAGE plpgsql
AS $$
DECLARE
    scrambledValue VARCHAR(1024);
    tempValue VARCHAR(1024);
    recordIndex INT;
    errorMessage VARCHAR(500);
BEGIN
    IF valueToScramble IS NULL OR TRIM(valueToScramble) = '' THEN RETURN valueToScramble; END IF;
    scrambledValue = '';
    recordIndex = FLOOR(1 + RANDOM() * 6680);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list24_0_2_0 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    tempValue = ' ';
    scrambledValue = scrambledValue || tempValue;
    recordIndex = FLOOR(1 + RANDOM() * 4261);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list24_0_2_1 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    tempValue = ' ';
    scrambledValue = scrambledValue || tempValue;
    recordIndex = FLOOR(1 + RANDOM() * 129);
    tempValue = (SELECT value1 FROM jd_temp_jumbledb_x_ext_list24_0_2_2 WHERE seq1 = recordIndex);
    scrambledValue = scrambledValue || tempValue;
    IF LENGTH(scrambledValue) > 160
    THEN
        scrambledValue = SUBSTR(scrambledValue, 1, 160);
    END IF;
    RETURN scrambledValue;
END;
$$;


ALTER FUNCTION public.jumbledb_x_ext_list24_0_2(valuetoscramble character varying) OWNER TO brl;

--
-- Name: jumbledb_x_hash_md5_2(character varying); Type: FUNCTION; Schema: public; Owner: brl
--

CREATE FUNCTION public.jumbledb_x_hash_md5_2(valuetoscramble character varying) RETURNS bigint
    LANGUAGE plpgsql
AS $$  DECLARE returnValue VARCHAR;  DECLARE valLength INT;  DECLARE c CHAR;  DECLARE cntr INT;  BEGIN    returnValue = ''; 	valLength = character_length(valueToScramble);  	valueToScramble = SUBSTR(valueToScramble, 1, 256); 	FOR cntr IN 1..valLength LOOP 		c = SUBSTR(valueToScramble, cntr, 1); 		IF ASCII(c) < 127 THEN 			IF ASCII(c) = 0 THEN 				returnValue = returnValue || ' '; 			ELSE 				returnValue = returnValue || c; 			END IF; 		ELSE 			returnValue = returnValue || '\' || UPPER(LPAD(TO_HEX(ASCII(c)), 4, '0')); 		END IF; 	END LOOP; 	RETURN ABS(('x' || SUBSTR(MD5(returnValue), 17, 16))::BIT(64)::BIGINT);  END; $$;


ALTER FUNCTION public.jumbledb_x_hash_md5_2(valuetoscramble character varying) OWNER TO brl;

--
-- Name: audit_server; Type: SERVER; Schema: -; Owner: postgres
--

CREATE SERVER audit_server FOREIGN DATA WRAPPER postgres_fdw OPTIONS (
    dbname 'dbo_audit',
    host '172.21.27.21',
    port '5432'
    );


ALTER SERVER audit_server OWNER TO postgres;

--
-- Name: USER MAPPING ibankdba SERVER audit_server; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR ibankdba SERVER audit_server OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING isfront SERVER audit_server; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR isfront SERVER audit_server OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING ocrm SERVER audit_server; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR ocrm SERVER audit_server OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING postgres SERVER audit_server; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR postgres SERVER audit_server OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: audit_server_rez_to_r; Type: SERVER; Schema: -; Owner: postgres
--

CREATE SERVER audit_server_rez_to_r FOREIGN DATA WRAPPER postgres_fdw OPTIONS (
    dbname 'dbo_audit',
    host '172.21.26.139',
    port '5434'
    );


ALTER SERVER audit_server_rez_to_r OWNER TO postgres;

--
-- Name: USER MAPPING ibankdba SERVER audit_server_rez_to_r; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR ibankdba SERVER audit_server_rez_to_r OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING isfront SERVER audit_server_rez_to_r; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR isfront SERVER audit_server_rez_to_r OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING ocrm SERVER audit_server_rez_to_r; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR ocrm SERVER audit_server_rez_to_r OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


--
-- Name: USER MAPPING postgres SERVER audit_server_rez_to_r; Type: USER MAPPING; Schema: -; Owner: postgres
--

CREATE USER MAPPING FOR postgres SERVER audit_server_rez_to_r OPTIONS (
    password 'CGtder34x',
    "user" 'isfront_to_audit'
    );


SET default_tablespace = '';

SET default_with_oids = false;

--
-- Name: acc_st_trn; Type: TABLE; Schema: isfront; Owner: brl
--

CREATE TABLE isfront.acc_st_trn (
                                    id bigint NOT NULL,
                                    version bigint NOT NULL,
                                    account_owner_inn character varying(12),
                                    account_owner_kpp character varying(9),
                                    account_owner_name character varying(1024),
                                    account_statement_id bigint NOT NULL,
                                    amount numeric(19,2) NOT NULL,
                                    bank_system_id character varying(255) NOT NULL,
                                    base_amount numeric(19,2),
                                    cashflow character varying(50),
                                    cpt_account character varying(255),
                                    cpt_bank_bic character varying(255),
                                    cpt_bank_correspondent_account character varying(255),
                                    cpt_bank_name character varying(255),
                                    cpt_card character varying(255),
                                    cpt_inn character varying(255),
                                    cpt_kpp character varying(255),
                                    cpt_name character varying(255),
                                    transaction_date timestamp without time zone,
                                    fk_uid character varying(255),
                                    transaction_number character varying(15),
                                    object_id character varying(255) NOT NULL,
                                    operation_type character varying(10) NOT NULL,
                                    perform_employee character varying(512),
                                    priority character varying(15),
                                    purpose character varying(1024),
                                    receipt_date date,
                                    statement_part bigint,
                                    charge_date timestamp without time zone,
                                    nds numeric(19,2),
                                    nds_type character varying(255),
                                    tax_document_date character varying(255),
                                    tax_document_number character varying(23),
                                    tax_kbk character varying(255),
                                    tax_okato character varying(255),
                                    tax_payment_type character varying(255),
                                    tax_period character varying(255),
                                    tax_reason_code character varying(2),
                                    tax_status character varying(2),
                                    tax_target character varying(255),
                                    fee_amount character varying(255),
                                    currency character varying(3),
                                    cpt_address character varying(255),
                                    purpose_code integer,
                                    original_amount numeric(19,2),
                                    original_currency character varying(3),
                                    param_mcc character varying(255),
                                    param_card character varying(16)
);


ALTER TABLE isfront.acc_st_trn OWNER TO brl;

--
-- Name: account; Type: TABLE; Schema: isfront; Owner: isfront
--

CREATE TABLE isfront.account (
                                 id bigint NOT NULL,
                                 version bigint NOT NULL,
                                 agency_id bigint NOT NULL,
                                 allow_in_payments boolean NOT NULL,
                                 allow_out_payments boolean NOT NULL,
                                 available_balance numeric(19,2),
                                 balance numeric(19,2) NOT NULL,
                                 currency character(3) NOT NULL,
                                 customer_id bigint NOT NULL,
                                 monetary_control boolean NOT NULL,
                                 name character varying(255),
                                 account_number character(20) NOT NULL,
                                 object_id character(36) NOT NULL,
                                 state character varying(32) NOT NULL,
                                 account_type character varying(32) NOT NULL,
                                 card_account boolean NOT NULL,
                                 grace boolean NOT NULL,
                                 kind character varying(32) NOT NULL,
                                 custom_name boolean,
                                 special_card_account boolean,
                                 has_blockage boolean,
                                 tariff_code character varying(64),
                                 default_account boolean,
                                 has_registry2 boolean,
                                 attributes character varying(255),
                                 open_date date,
                                 invisible boolean,
                                 tariff_end_date date,
                                 tariff_start_date date,
                                 update_time timestamp without time zone,
                                 locked_amount numeric(19,2),
                                 bank_system_id character varying(255),
                                 tariff_name character varying(255),
                                 cash_flow text,
                                 avail_balance_rub numeric(19,2),
                                 blockages_amount numeric(19,2),
                                 charge_amount numeric(19,2),
                                 hold_amount numeric(19,2),
                                 interest_rate numeric(19,2),
                                 last_date timestamp without time zone,
                                 limit_overdraft numeric(19,2),
                                 registry2amount numeric(19,2),
                                 sort_order integer,
                                 credit_amount numeric(19,2),
                                 most_active boolean,
                                 product_name character varying(255),
                                 income_amount numeric(19,2),
                                 bonus_program_state character varying(255),
                                 available_bonuses numeric(19,2),
                                 accrued_bonuses numeric(19,2),
                                 sbp_default boolean,
                                 overdraft_status character varying(50),
                                 ofd_receipt boolean,
                                 can_close boolean NOT NULL,
                                 contract_number character varying(32),
                                 bonus_progr_group_first_categ character varying(2),
                                 bonus_progr_group_second_categ character varying(2),
                                 bonus_progr_group_third_categ character varying(2),
                                 bon_progr_group_sel_categ_date timestamp without time zone,
                                 allow_loan_repayment boolean DEFAULT false NOT NULL,
                                 petition_id bigint,
                                 client_sbp_id character varying(255),
                                 next_tariff_name character varying(255),
                                 next_tariff_code character varying(64),
                                 next_tariff_start_date date,
                                 next_tariff_end_date date,
                                 allow_out_refinance boolean NOT NULL,
                                 allow_in_refinance boolean NOT NULL,
                                 available_over numeric(19,2),
                                 product_code character varying(30),
                                 profit boolean,
                                 overdraft_id bigint,
                                 loan_balance numeric(19,2),
                                 mvk_main_dog character varying(20),
                                 can_acc_ref boolean,
                                 tariff_plan_name character varying(255),
                                 accumul_accumulative_type character varying(255),
                                 accumul_current_rate numeric(19,2),
                                 accumul_min_amount numeric(19,2),
                                 accumul_trans_act_amount numeric(19,2),
                                 accumul_average_amount numeric(19,2),
                                 accumul_max_up_rate_amount numeric(19,2),
                                 accumul_up_rate_range text,
                                 cc_limit_day numeric(19,2),
                                 cc_limit_month numeric(19,2),
                                 accumul_change_scheme_date date,
                                 use_default_bonus_program boolean DEFAULT false NOT NULL,
                                 can_izp boolean DEFAULT false NOT NULL
);


ALTER TABLE isfront.account OWNER TO isfront;

--
-- Name: account_aggregates; Type: TABLE; Schema: isfront; Owner: isfront
--

CREATE TABLE isfront.account_aggregates (
                                            id bigint NOT NULL,
                                            version bigint NOT NULL,
                                            account_id bigint NOT NULL,
                                            crypto_provider character varying(16),
                                            day_amount numeric(19,2) NOT NULL,
                                            last_updated timestamp without time zone NOT NULL,
                                            month_amount numeric(19,2) NOT NULL,
                                            object_id character(36) NOT NULL,
                                            operation_class character varying(32) NOT NULL,
                                            week_amount numeric(19,2) NOT NULL,
                                            additional_auth boolean,
                                            ecp_crypto_provider character varying(16),
                                            limit_access_type character varying(255),
                                            register_device boolean,
                                            day_operation_count integer,
                                            month_operation_count integer,
                                            week_operation_count integer
);


ALTER TABLE isfront.account_aggregates OWNER TO isfront;

--
-- Name: account_balance_history; Type: TABLE; Schema: isfront; Owner: isfront
--

CREATE TABLE isfront.account_balance_history (
                                                 id bigint NOT NULL,
                                                 version bigint NOT NULL,
                                                 account_number character varying(20) NOT NULL,
                                                 balance numeric(19,2) NOT NULL,
                                                 currency character varying(3) NOT NULL,
                                                 date_balance date NOT NULL,
                                                 object_id character varying(36) NOT NULL
);


ALTER TABLE isfront.account_balance_history OWNER TO isfront;

--
-- Name: account_day_balance; Type: TABLE; Schema: isfront; Owner: isfront
--

CREATE TABLE isfront.account_day_balance (
                                             id bigint NOT NULL,
                                             version bigint NOT NULL,
                                             account_number character varying(255) NOT NULL,
                                             date date NOT NULL,
                                             object_id character varying(255) NOT NULL,
                                             rest numeric(19,2) NOT NULL,
                                             type character varying(255) NOT NULL
);


ALTER TABLE isfront.account_day_balance OWNER TO isfront;

--
-- Name: account_filter; Type: TABLE; Schema: isfront; Owner: isfront
--
