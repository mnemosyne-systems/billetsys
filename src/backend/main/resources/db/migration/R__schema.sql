-- Eclipse Public License - v 2.0
--
-- THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
-- PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
-- OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.

-- The complete schema in one repeatable Flyway script. Statements must remain
-- idempotent so Flyway can run this on fresh databases and on pre-Flyway
-- installations baselined at version 0.

CREATE TABLE IF NOT EXISTS countries (
    code varchar(3) not null,
    id bigint generated always as identity,
    name varchar(255) not null,
    primary key (id)
);

CREATE TABLE IF NOT EXISTS timezones (
    country_id bigint not null,
    id bigint generated always as identity,
    name varchar(255) not null,
    primary key (id),
    constraint FKlvig1dena217lnal2sn18a3ja foreign key (country_id) references countries
);

CREATE TABLE IF NOT EXISTS users (
    active boolean default true not null,
    page_size integer,
    country_id bigint,
    id bigint generated always as identity,
    timezone_id bigint,
    email varchar(255) not null,
    email_format varchar(255),
    preferred_language varchar(2),
    full_name varchar(255),
    keycloak_id varchar(255) unique,
    logo_base64 text,
    message_sort_direction varchar(255),
    name varchar(255) not null,
    password_hash varchar(255),
    phone_extension varchar(255),
    phone_number varchar(255),
    social varchar(255),
    user_type varchar(255) not null,
    primary key (id),
    constraint uk_users_email unique (email),
    constraint FKjlpks00ofkq3sqd9hqiavv5lg foreign key (country_id) references countries,
    constraint FKird46ltuv0ogf3e2c0y9qfyg2 foreign key (timezone_id) references timezones
);
ALTER TABLE users ADD COLUMN IF NOT EXISTS preferred_language varchar(2);

CREATE TABLE IF NOT EXISTS companies (
    country_id bigint,
    id bigint generated always as identity,
    ticket_sequence bigint,
    timezone_id bigint,
    address1 varchar(255),
    address2 varchar(255),
    city varchar(255),
    name varchar(255) not null,
    phone_number varchar(255),
    state varchar(255),
    zip varchar(255),
    primary key (id),
    constraint FKgxxhbvgpkekmmrpvwsjei1aq5 foreign key (country_id) references countries,
    constraint FK298bsi0vdnubdrl9tctwm6a60 foreign key (timezone_id) references timezones
);

CREATE TABLE IF NOT EXISTS company_users (
    company_id bigint not null,
    user_id bigint not null,
    constraint FKqya3ry7anconlbhk6qgssd4y foreign key (user_id) references users,
    constraint FKfhsla97frqkltiqikh4dbc1yt foreign key (company_id) references companies
);

CREATE TABLE IF NOT EXISTS installations (
    ticket_auto_close_days integer,
    ticket_grouping_escalate boolean,
    use_24_hour_clock boolean,
    company_id bigint not null unique,
    id bigint generated always as identity,
    admin_role_color varchar(255),
    admin_role_icon varchar(255),
    background_base64 text,
    buttons_color varchar(255),
    external_role_color varchar(255),
    external_role_icon varchar(255),
    header_footer_color varchar(255),
    headers_color varchar(255),
    logo_base64 text,
    name varchar(255) not null,
    singleton_key varchar(255) not null unique,
    superuser_role_color varchar(255),
    superuser_role_icon varchar(255),
    support_role_color varchar(255),
    support_role_icon varchar(255),
    tam_role_color varchar(255),
    tam_role_icon varchar(255),
    user_role_color varchar(255),
    user_role_icon varchar(255),
    primary key (id),
    constraint FK6ctcc8k7gcogodyfjoikiln65 foreign key (company_id) references companies
);

CREATE TABLE IF NOT EXISTS categories (
    is_default boolean not null,
    id bigint generated always as identity,
    description text,
    name varchar(255) not null,
    primary key (id)
);

CREATE TABLE IF NOT EXISTS articles (
    id bigint generated always as identity,
    body text not null,
    tags text,
    title varchar(255) not null,
    primary key (id),
    constraint uk_articles_title unique (title)
);

CREATE TABLE IF NOT EXISTS entitlements (
    id bigint generated always as identity,
    description varchar(255) not null,
    name varchar(255) not null,
    primary key (id)
);

CREATE TABLE IF NOT EXISTS support_levels (
    fromDay integer,
    fromTime integer,
    level integer,
    toDay integer,
    toTime integer,
    country_id bigint,
    id bigint generated always as identity,
    timezone_id bigint,
    color varchar(255),
    description varchar(255),
    name varchar(255),
    primary key (id),
    constraint FK3nfr6i8p7qgxsvidauolyfonu foreign key (country_id) references countries,
    constraint FK1x4u2b0e2fqopr9thd2wntivw foreign key (timezone_id) references timezones
);

CREATE TABLE IF NOT EXISTS entitlement_support_levels (
    entitlement_id bigint not null,
    support_level_id bigint not null,
    constraint FKrh2w31cf98oa39r34sbleqi4u foreign key (support_level_id) references support_levels,
    constraint FKqabhbkjt565o3tgx98bm651uh foreign key (entitlement_id) references entitlements
);

CREATE TABLE IF NOT EXISTS company_entitlements (
    date date,
    duration integer,
    company_id bigint not null,
    entitlement_id bigint not null,
    id bigint generated always as identity,
    support_level_id bigint not null,
    primary key (id),
    constraint FK8474lkks23n3tg95rbbmur41v foreign key (company_id) references companies,
    constraint FKc6qj8r2alhao93di009kmuset foreign key (entitlement_id) references entitlements,
    constraint FKk1q06t7e91dk0cojgcvra77yi foreign key (support_level_id) references support_levels
);

CREATE TABLE IF NOT EXISTS versions (
    date date not null,
    entitlement_id bigint not null,
    id bigint generated always as identity,
    name varchar(255) not null,
    primary key (id),
    constraint FKlxecwdyc2vi67yn70ilut2fwi foreign key (entitlement_id) references entitlements
);

CREATE TABLE IF NOT EXISTS tickets (
    rating integer,
    affects_version_id bigint,
    category_id bigint,
    company_entitlement_id bigint,
    company_id bigint not null,
    id bigint generated always as identity,
    requester_id bigint,
    resolved_at timestamp(6),
    resolved_version_id bigint,
    rating_comment varchar(2000),
    external_issue_link varchar(255),
    name varchar(255) not null,
    status varchar(255) not null,
    title varchar(255),
    primary key (id),
    constraint FKgtd2iqxcm6xe3xs4y5qq1jrhe foreign key (affects_version_id) references versions,
    constraint FK40lfvi239woyqe915ww8b9996 foreign key (category_id) references categories,
    constraint FKj390qeigmp1p2x8sfckpe0770 foreign key (company_id) references companies,
    constraint FKby52uqjpi0jtc7ksawo51asl7 foreign key (company_entitlement_id) references company_entitlements,
    constraint FKdp5i1hou98n2co3e49fffh9fp foreign key (requester_id) references users,
    constraint FKcvaq63qfrrwjllsh8aor38lyb foreign key (resolved_version_id) references versions
);

CREATE TABLE IF NOT EXISTS ticket_supports (
    ticket_id bigint not null,
    user_id bigint not null,
    constraint FKbtk9vh2psdsfjow7s3evo065d foreign key (user_id) references users,
    constraint FKdaknm85x1vmw2bgya1pc1ewq1 foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS ticket_tams (
    ticket_id bigint not null,
    user_id bigint not null,
    constraint FK9hcg32danjm6e9a31xatt5dio foreign key (user_id) references users,
    constraint FKq0rt2fct3726b8khpw2s2ujtn foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS ticket_externals (
    ticket_id bigint not null,
    user_id bigint not null,
    constraint FKmw0evqagu2cwwcx3vhgpeqlun foreign key (user_id) references users,
    constraint FKfjw7xjxas18clk4x7tb8x0vui foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS ticket_participants (
    ticket_id bigint not null,
    user_id bigint not null,
    constraint FKlafhsosa6scthcwm5kdfhvvlr foreign key (user_id) references users,
    constraint FK51yy4vw9idd8yxwjvegvnm00x foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS messages (
    is_public boolean default true not null,
    author_id bigint,
    date timestamp(6) not null,
    id bigint generated always as identity,
    ticket_id bigint not null,
    body text not null,
    primary key (id),
    constraint FKowtlim26svclkatusptbgi7u1 foreign key (author_id) references users,
    constraint FK6iv985o3ybdk63srj731en4ba foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS attachments (
    article_id bigint,
    category_id bigint,
    id bigint generated always as identity,
    message_id bigint,
    mimeType varchar(255) not null,
    name varchar(255) not null,
    data bytea not null,
    primary key (id),
    constraint FK16usfwkenr19gtvwnwu0ivaso foreign key (article_id) references articles,
    constraint FK4fccvbtitqy5xu2436bw6b8e9 foreign key (category_id) references categories,
    constraint FKcf4ta8qdkixetfy7wnqfv3vkv foreign key (message_id) references messages
);

CREATE TABLE IF NOT EXISTS cross_references (
    createdAt timestamp(6) not null,
    id bigint generated always as identity,
    message_id bigint not null,
    source_ticket_id bigint not null,
    target_id bigint not null,
    target_type varchar(255) not null,
    primary key (id),
    constraint uk_cross_ref_msg_type_target unique (message_id, target_type, target_id),
    constraint FKjpvixosruo5nwbrxfa2b7vbru foreign key (message_id) references messages,
    constraint FK8ibd24f81eobwhdd92oi1gfvh foreign key (source_ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS custom_fields (
    active boolean not null,
    is_required boolean default false not null,
    sort_order integer not null,
    id bigint generated always as identity,
    field_type varchar(16) not null,
    description text,
    name varchar(255) not null,
    name_key varchar(255) not null,
    primary key (id),
    constraint uk_custom_fields_name_key unique (name_key)
);

CREATE TABLE IF NOT EXISTS custom_field_options (
    sort_order integer not null,
    custom_field_id bigint not null,
    id bigint generated always as identity,
    label text not null,
    primary key (id),
    constraint uk_custom_field_option_label unique (custom_field_id, label),
    constraint FKmpck8khsjj3klwl0buxey9jwd foreign key (custom_field_id) references custom_fields
);

CREATE TABLE IF NOT EXISTS ticket_custom_field_values (
    date_value date,
    number_value numeric(38,10),
    custom_field_id bigint not null,
    id bigint generated always as identity,
    ticket_id bigint not null,
    text_value text,
    primary key (id),
    constraint uk_ticket_custom_field unique (ticket_id, custom_field_id),
    constraint FK9k5iofpmcrn25tca3f5hx784c foreign key (custom_field_id) references custom_fields,
    constraint FKoy7mt24yag1n07lcvma9f8660 foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS events (
    company_id bigint,
    created_at timestamp(6) not null,
    event_key bigint,
    event_type bigint,
    id bigint generated always as identity,
    user_id bigint,
    event_value varchar(255),
    primary key (id)
);

CREATE TABLE IF NOT EXISTS ticket_import_batches (
    created_count integer not null,
    failed_count integer not null,
    skipped_count integer not null,
    actor_id bigint,
    completed_at timestamp(6),
    id bigint generated always as identity,
    started_at timestamp(6) not null,
    file_name varchar(255),
    source_type varchar(255) not null,
    status varchar(255) not null,
    primary key (id),
    constraint FKjw50539npif5fetxynk1sk807 foreign key (actor_id) references users
);

CREATE TABLE IF NOT EXISTS ticket_import_records (
    row_number integer not null,
    batch_id bigint not null,
    id bigint generated always as identity,
    ticket_id bigint,
    error_message text,
    result varchar(255) not null,
    source_key varchar(255) not null,
    source_system varchar(255) not null,
    primary key (id),
    constraint uk_ticket_import_batch_source unique (batch_id, source_system, source_key),
    constraint FKh153ghen6id8fc6u0h0n6fy9y foreign key (batch_id) references ticket_import_batches,
    constraint FK9hehu99o5k5awk3hif2dymwft foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS ticket_stack_traces (
    occurrence_count integer not null,
    created_at timestamp(6) not null,
    id bigint generated always as identity,
    last_seen_at timestamp(6) not null,
    message_id bigint,
    ticket_id bigint not null,
    fingerprint varchar(64) not null,
    stack_trace text not null,
    primary key (id),
    constraint uk_ticket_stack_trace unique (ticket_id, fingerprint),
    constraint FKegnpugwnwxacflfo3q9w621mm foreign key (ticket_id) references tickets
);

CREATE TABLE IF NOT EXISTS user_availability (
    end_date date not null,
    start_date date not null,
    company_id bigint,
    id bigint generated always as identity,
    user_id bigint,
    reason varchar(255),
    scope varchar(255) not null,
    primary key (id),
    constraint FKn0m60kpcpp3mfes5esuvnj7i7 foreign key (company_id) references companies,
    constraint FKh3g4yjvo392hpgfk55231cjfm foreign key (user_id) references users
);

CREATE INDEX IF NOT EXISTS idx_events_company_id on events (company_id);

CREATE INDEX IF NOT EXISTS idx_events_key_type_created_at on events (event_key, event_type, created_at);

CREATE INDEX IF NOT EXISTS idx_ticket_custom_field_text on ticket_custom_field_values (custom_field_id, text_value);

CREATE INDEX IF NOT EXISTS idx_ticket_custom_field_number on ticket_custom_field_values (custom_field_id, number_value);

CREATE INDEX IF NOT EXISTS idx_ticket_custom_field_date on ticket_custom_field_values (custom_field_id, date_value);

CREATE INDEX IF NOT EXISTS idx_ticket_stack_trace_fingerprint on ticket_stack_traces (fingerprint);
