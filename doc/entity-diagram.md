<!--
  Eclipse Public License - v 2.0

    THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
    PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
    OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
-->

# Entity Diagram

```mermaid
erDiagram
    COUNTRY {
        BIGINT id PK
        STRING name
        STRING code
    }

    TIMEZONE {
        BIGINT id PK
        STRING name
        BIGINT country_id FK
    }

    COMPANY {
        BIGINT id PK
        STRING name
        BIGINT ticket_sequence
        STRING address1
        STRING address2
        STRING city
        STRING state
        STRING zip
        STRING phone_number
        BIGINT country_id FK
        BIGINT timezone_id FK
    }

    INSTALLATION {
        BIGINT id PK
        STRING name
        TEXT logo_base64
        TEXT background_base64
        STRING header_footer_color
        STRING headers_color
        STRING buttons_color
        BOOLEAN use_24_hour_clock
        INT ticket_auto_close_days
        STRING engineering_email
        BOOLEAN auto_escalate
        INT auto_escalate_hours
        TIMESTAMP auto_escalate_since
        STRING singleton_key
        BIGINT company_id FK
    }

    USER {
        BIGINT id PK
        STRING name
        STRING full_name
        STRING email
        STRING email_format
        STRING social
        STRING phone_number
        STRING phone_extension
        STRING user_type
        STRING password_hash
        TEXT logo_base64
        BIGINT country_id FK
        BIGINT timezone_id FK
    }

    USER_SUPPORT_TIER {
        BIGINT user_id PK, FK
        INT tier PK
    }

    TICKET_ESCALATION {
        BIGINT id PK
        BIGINT ticket_id FK
        INT from_tier
        INT to_tier
        BIGINT from_user_id
        BIGINT to_user_id
        BIGINT actor_id
        BOOLEAN automatic
        TIMESTAMP created_at
    }

    TICKET {
        BIGINT id PK
        STRING name
        STRING title
        STRING status
        INT support_tier
        INT rating
        STRING rating_comment
        DATETIME resolved_at
        BIGINT company_id FK
        BIGINT requester_id FK
        BIGINT company_entitlement_id FK
        BIGINT affects_version_id FK
        BIGINT resolved_version_id FK
        BIGINT category_id FK
        STRING external_issue_link
        ARRAY external_contributors
    }

    MESSAGE {
        BIGINT id PK
        TEXT body
        DATETIME date
        BIGINT ticket_id FK
        BIGINT author_id FK
        BOOLEAN is_public
    }

    ATTACHMENT {
        BIGINT id PK
        STRING name
        STRING mime_type
        BYTEA data
        BIGINT message_id FK
        BIGINT article_id FK
        BIGINT category_id FK
    }

    CROSS_REFERENCE {
        BIGINT id PK
        BIGINT message_id FK
        BIGINT source_ticket_id FK
        STRING target_type
        BIGINT target_id
        DATETIME created_at
    }

    ARTICLE {
        BIGINT id PK
        STRING title
        TEXT tags
        TEXT body
    }

    ENTITLEMENT {
        BIGINT id PK
        STRING name
        STRING description
    }

    VERSION {
        BIGINT id PK
        STRING name
        DATE date
        BIGINT entitlement_id FK
    }

    LEVEL {
        BIGINT id PK
        STRING name
        STRING description
        INT level
        STRING color
        INT from_day
        INT from_time
        INT to_day
        INT to_time
        BIGINT country_id FK
        BIGINT timezone_id FK
    }

    CATEGORY {
        BIGINT id PK
        STRING name
        STRING description
        BOOLEAN is_default
    }

    COMPANY_ENTITLEMENT {
        BIGINT id PK
        BIGINT company_id FK
        BIGINT entitlement_id FK
        BIGINT support_level_id FK
        DATE date
        INT duration
    }

    ENTITLEMENT_SUPPORT_LEVEL {
        BIGINT entitlement_id PK, FK
        BIGINT support_level_id PK, FK
    }

    COUNTRY ||--o{ TIMEZONE : has
    COUNTRY ||--o{ COMPANY : locates
    COUNTRY ||--o{ USER : locates
    TIMEZONE ||--o{ COMPANY : assigns
    COMPANY ||--|| INSTALLATION : has
    TIMEZONE ||--o{ USER : assigns
    TIMEZONE ||--o{ LEVEL : assigns
    COMPANY ||--o{ TICKET : has
    COMPANY }o--o{ USER : associates
    COMPANY ||--o{ COMPANY_ENTITLEMENT : has
    USER ||--o{ TICKET : requests
    TICKET ||--o{ MESSAGE : has
    TICKET ||--o{ TICKET_ESCALATION : has
    USER ||--o{ USER_SUPPORT_TIER : has
    TICKET }o--o{ USER : "support assigned"
    TICKET }o--o{ USER : "tam assigned"
    MESSAGE ||--o{ ATTACHMENT : has
    ARTICLE ||--o{ ATTACHMENT : has
    CATEGORY ||--o{ ATTACHMENT : categorizes
    MESSAGE }o--|| USER : authored
    ENTITLEMENT ||--o{ COMPANY_ENTITLEMENT : includes
    ENTITLEMENT ||--o{ VERSION : has
    VERSION ||--o{ TICKET : affects
    VERSION ||--o{ TICKET : resolves
    ENTITLEMENT ||--o{ ENTITLEMENT_SUPPORT_LEVEL : maps
    COUNTRY ||--o{ LEVEL : locates
    LEVEL ||--o{ COMPANY_ENTITLEMENT : levels
    LEVEL ||--o{ ENTITLEMENT_SUPPORT_LEVEL : maps
    COMPANY_ENTITLEMENT ||--o{ TICKET : applies
    CATEGORY ||--o{ TICKET : categorizes
    MESSAGE ||--o{ CROSS_REFERENCE : generates
    TICKET ||--o{ CROSS_REFERENCE : sources
```
