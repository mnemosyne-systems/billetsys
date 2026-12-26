-- Eclipse Public License - v 2.0
--
-- THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
-- PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
-- OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.

-- A connected 0.4.0 dataset covering every table, including private messages,
-- binary attachments, custom field values, import history and identity counters.
INSERT INTO countries (code, name) VALUES ('DE', 'Germany');
INSERT INTO timezones (country_id, name) VALUES (1, 'Europe/Berlin');
INSERT INTO companies (country_id, timezone_id, ticket_sequence, name, address1, phone_number)
    VALUES (1, 1, 42, 'München Support', 'Straße 1', '+49 123');
INSERT INTO users (active, country_id, timezone_id, email, name, full_name, password_hash,
                   user_type, page_size, email_format, message_sort_direction)
    VALUES (true, 1, 1, 'legacy@example.invalid', 'legacy', 'Legacy User', 'preserve-this-hash',
            'user', 25, 'html', 'desc');
INSERT INTO company_users (company_id, user_id) VALUES (1, 1);
INSERT INTO categories (is_default, name, description) VALUES (true, 'Support', 'Existing category');
INSERT INTO support_levels (country_id, timezone_id, level, name, description, color,
                            fromDay, toDay, fromTime, toTime)
    VALUES (1, 1, 1, 'Standard', 'Existing support', '#123456', 1, 5, 900, 1700);
INSERT INTO entitlements (name, description) VALUES ('Legacy product', 'Existing entitlement');
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id) VALUES (1, 1);
INSERT INTO company_entitlements (company_id, entitlement_id, support_level_id, date, duration)
    VALUES (1, 1, 1, '2025-01-01', 365);
INSERT INTO versions (entitlement_id, name, date) VALUES (1, '0.4.0', '2025-01-01');
INSERT INTO installations (company_id, name, singleton_key, ticket_auto_close_days,
                           ticket_grouping_escalate, use_24_hour_clock, logo_base64)
    VALUES (1, 'Existing installation', 'installation', 30, true, true, 'bGVnYWN5');
INSERT INTO tickets (company_id, company_entitlement_id, category_id, requester_id,
                     affects_version_id, resolved_version_id, resolved_at, name, title,
                     status, rating, rating_comment, external_issue_link)
    VALUES (1, 1, 1, 1, 1, 1, '2025-02-03 12:34:56.123456', 'LEGACY-42',
            'Keep this ticket — Grüße', 'Closed', 5, 'Existing rating', 'https://example.invalid/42');
INSERT INTO messages (ticket_id, author_id, date, body, is_public)
    VALUES (1, 1, '2025-02-03 12:34:56.123456', 'Public message with Unicode: Grüße', true),
           (1, 1, '2025-02-03 12:35:56.654321', 'Private message must stay private', false);
INSERT INTO articles (title, body, tags) VALUES ('Legacy article', 'Existing article body', 'legacy,support');
INSERT INTO attachments (article_id, category_id, message_id, mimeType, name, data)
    VALUES (1, 1, 2, 'application/octet-stream', 'legacy.bin', decode('00017fff80ff', 'hex'));
INSERT INTO cross_references (createdAt, message_id, source_ticket_id, target_id, target_type)
    VALUES ('2025-02-03 12:35:56.654321', 2, 1, 1, 'article');
INSERT INTO custom_fields (active, is_required, sort_order, field_type, name, name_key)
    VALUES (true, true, 1, 'TEXT', 'Notes', 'notes'),
           (true, false, 2, 'NUMBER', 'Amount', 'amount'),
           (true, false, 3, 'DATE', 'Due', 'due'),
           (true, false, 4, 'SELECT', 'Choice', 'choice');
INSERT INTO custom_field_options (sort_order, custom_field_id, label) VALUES (1, 4, 'Existing option');
INSERT INTO ticket_custom_field_values (ticket_id, custom_field_id, text_value, number_value, date_value)
    VALUES (1, 1, 'Preserve text', null, null),
           (1, 2, null, 1234567890.1234567890, null),
           (1, 3, null, null, '2025-06-30'),
           (1, 4, 'Existing option', null, null);
INSERT INTO ticket_externals (ticket_id, user_id) VALUES (1, 1);
INSERT INTO ticket_participants (ticket_id, user_id) VALUES (1, 1);
INSERT INTO ticket_supports (ticket_id, user_id) VALUES (1, 1);
INSERT INTO ticket_tams (ticket_id, user_id) VALUES (1, 1);
INSERT INTO ticket_import_batches (created_count, failed_count, skipped_count, actor_id,
                                   started_at, completed_at, file_name, source_type, status)
    VALUES (1, 0, 0, 1, '2025-02-01 10:00:00', '2025-02-01 10:01:00', 'legacy.csv', 'csv', 'Completed');
INSERT INTO ticket_import_records (row_number, batch_id, ticket_id, result, source_key, source_system)
    VALUES (1, 1, 1, 'created', 'old-42', 'legacy');
INSERT INTO ticket_stack_traces (occurrence_count, created_at, last_seen_at, message_id,
                                ticket_id, fingerprint, stack_trace)
    VALUES (2, '2025-02-01 10:00:00', '2025-02-03 12:35:56.654321', 2, 1,
            '0123456789abcdef', 'java.lang.IllegalStateException: legacy');
INSERT INTO user_availability (end_date, start_date, company_id, user_id, reason, scope)
    VALUES ('2025-06-10', '2025-06-01', 1, 1, 'Existing absence', 'PERSONAL');
INSERT INTO events (company_id, created_at, event_key, event_type, user_id, event_value)
    VALUES (1, '2025-02-03 12:35:56.654321', 1, 1, 1, 'Existing audit event');
