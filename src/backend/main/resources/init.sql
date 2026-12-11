/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

-- =====================
-- COUNTRIES
-- =====================
INSERT INTO countries (name, code) VALUES ('United States', 'US');
INSERT INTO countries (name, code) VALUES ('United Kingdom', 'GB');
INSERT INTO countries (name, code) VALUES ('Canada', 'CA');
INSERT INTO countries (name, code) VALUES ('Australia', 'AU');
INSERT INTO countries (name, code) VALUES ('Germany', 'DE');
INSERT INTO countries (name, code) VALUES ('France', 'FR');
INSERT INTO countries (name, code) VALUES ('Japan', 'JP');
INSERT INTO countries (name, code) VALUES ('China', 'CN');
INSERT INTO countries (name, code) VALUES ('India', 'IN');
INSERT INTO countries (name, code) VALUES ('Brazil', 'BR');
INSERT INTO countries (name, code) VALUES ('Egypt', 'EG');
INSERT INTO countries (name, code) VALUES ('South Africa', 'ZA');
INSERT INTO countries (name, code) VALUES ('Mexico', 'MX');
INSERT INTO countries (name, code) VALUES ('Spain', 'ES');
INSERT INTO countries (name, code) VALUES ('Italy', 'IT');
INSERT INTO countries (name, code) VALUES ('Netherlands', 'NL');
INSERT INTO countries (name, code) VALUES ('Sweden', 'SE');
INSERT INTO countries (name, code) VALUES ('Norway', 'NO');
INSERT INTO countries (name, code) VALUES ('Denmark', 'DK');
INSERT INTO countries (name, code) VALUES ('Finland', 'FI');
INSERT INTO countries (name, code) VALUES ('Poland', 'PL');
INSERT INTO countries (name, code) VALUES ('Russia', 'RU');
INSERT INTO countries (name, code) VALUES ('South Korea', 'KR');
INSERT INTO countries (name, code) VALUES ('Singapore', 'SG');
INSERT INTO countries (name, code) VALUES ('United Arab Emirates', 'AE');
INSERT INTO countries (name, code) VALUES ('Saudi Arabia', 'SA');
INSERT INTO countries (name, code) VALUES ('Turkey', 'TR');
INSERT INTO countries (name, code) VALUES ('Argentina', 'AR');
INSERT INTO countries (name, code) VALUES ('Chile', 'CL');
INSERT INTO countries (name, code) VALUES ('Colombia', 'CO');
INSERT INTO countries (name, code) VALUES ('Peru', 'PE');
INSERT INTO countries (name, code) VALUES ('New Zealand', 'NZ');
INSERT INTO countries (name, code) VALUES ('Ireland', 'IE');
INSERT INTO countries (name, code) VALUES ('Switzerland', 'CH');
INSERT INTO countries (name, code) VALUES ('Austria', 'AT');
INSERT INTO countries (name, code) VALUES ('Belgium', 'BE');
INSERT INTO countries (name, code) VALUES ('Portugal', 'PT');
INSERT INTO countries (name, code) VALUES ('Greece', 'GR');
INSERT INTO countries (name, code) VALUES ('Czech Republic', 'CZ');
INSERT INTO countries (name, code) VALUES ('Romania', 'RO');
INSERT INTO countries (name, code) VALUES ('Hungary', 'HU');
INSERT INTO countries (name, code) VALUES ('Ukraine', 'UA');
INSERT INTO countries (name, code) VALUES ('Thailand', 'TH');
INSERT INTO countries (name, code) VALUES ('Vietnam', 'VN');
INSERT INTO countries (name, code) VALUES ('Indonesia', 'ID');
INSERT INTO countries (name, code) VALUES ('Malaysia', 'MY');
INSERT INTO countries (name, code) VALUES ('Philippines', 'PH');
INSERT INTO countries (name, code) VALUES ('Pakistan', 'PK');
INSERT INTO countries (name, code) VALUES ('Bangladesh', 'BD');

-- =====================
-- TIMEZONES
-- =====================
-- United States
INSERT INTO timezones (name, country_id) VALUES ('America/New_York', (SELECT id FROM countries WHERE code = 'US'));
INSERT INTO timezones (name, country_id) VALUES ('America/Chicago', (SELECT id FROM countries WHERE code = 'US'));
INSERT INTO timezones (name, country_id) VALUES ('America/Denver', (SELECT id FROM countries WHERE code = 'US'));
INSERT INTO timezones (name, country_id) VALUES ('America/Los_Angeles', (SELECT id FROM countries WHERE code = 'US'));
INSERT INTO timezones (name, country_id) VALUES ('America/Anchorage', (SELECT id FROM countries WHERE code = 'US'));
INSERT INTO timezones (name, country_id) VALUES ('Pacific/Honolulu', (SELECT id FROM countries WHERE code = 'US'));

-- United Kingdom
INSERT INTO timezones (name, country_id) VALUES ('Europe/London', (SELECT id FROM countries WHERE code = 'GB'));

-- Canada
INSERT INTO timezones (name, country_id) VALUES ('America/Toronto', (SELECT id FROM countries WHERE code = 'CA'));
INSERT INTO timezones (name, country_id) VALUES ('America/Vancouver', (SELECT id FROM countries WHERE code = 'CA'));
INSERT INTO timezones (name, country_id) VALUES ('America/Edmonton', (SELECT id FROM countries WHERE code = 'CA'));
INSERT INTO timezones (name, country_id) VALUES ('America/Halifax', (SELECT id FROM countries WHERE code = 'CA'));

-- Australia
INSERT INTO timezones (name, country_id) VALUES ('Australia/Sydney', (SELECT id FROM countries WHERE code = 'AU'));
INSERT INTO timezones (name, country_id) VALUES ('Australia/Melbourne', (SELECT id FROM countries WHERE code = 'AU'));
INSERT INTO timezones (name, country_id) VALUES ('Australia/Brisbane', (SELECT id FROM countries WHERE code = 'AU'));
INSERT INTO timezones (name, country_id) VALUES ('Australia/Perth', (SELECT id FROM countries WHERE code = 'AU'));

-- Germany
INSERT INTO timezones (name, country_id) VALUES ('Europe/Berlin', (SELECT id FROM countries WHERE code = 'DE'));

-- France
INSERT INTO timezones (name, country_id) VALUES ('Europe/Paris', (SELECT id FROM countries WHERE code = 'FR'));

-- Japan
INSERT INTO timezones (name, country_id) VALUES ('Asia/Tokyo', (SELECT id FROM countries WHERE code = 'JP'));

-- China
INSERT INTO timezones (name, country_id) VALUES ('Asia/Shanghai', (SELECT id FROM countries WHERE code = 'CN'));

-- India
INSERT INTO timezones (name, country_id) VALUES ('Asia/Kolkata', (SELECT id FROM countries WHERE code = 'IN'));

-- Brazil
INSERT INTO timezones (name, country_id) VALUES ('America/Sao_Paulo', (SELECT id FROM countries WHERE code = 'BR'));

-- Egypt
INSERT INTO timezones (name, country_id) VALUES ('Africa/Cairo', (SELECT id FROM countries WHERE code = 'EG'));

-- South Africa
INSERT INTO timezones (name, country_id) VALUES ('Africa/Johannesburg', (SELECT id FROM countries WHERE code = 'ZA'));

-- Mexico
INSERT INTO timezones (name, country_id) VALUES ('America/Mexico_City', (SELECT id FROM countries WHERE code = 'MX'));

-- Spain
INSERT INTO timezones (name, country_id) VALUES ('Europe/Madrid', (SELECT id FROM countries WHERE code = 'ES'));

-- Italy
INSERT INTO timezones (name, country_id) VALUES ('Europe/Rome', (SELECT id FROM countries WHERE code = 'IT'));

-- Netherlands
INSERT INTO timezones (name, country_id) VALUES ('Europe/Amsterdam', (SELECT id FROM countries WHERE code = 'NL'));

-- Sweden
INSERT INTO timezones (name, country_id) VALUES ('Europe/Stockholm', (SELECT id FROM countries WHERE code = 'SE'));

-- Norway
INSERT INTO timezones (name, country_id) VALUES ('Europe/Oslo', (SELECT id FROM countries WHERE code = 'NO'));

-- Denmark
INSERT INTO timezones (name, country_id) VALUES ('Europe/Copenhagen', (SELECT id FROM countries WHERE code = 'DK'));

-- Finland
INSERT INTO timezones (name, country_id) VALUES ('Europe/Helsinki', (SELECT id FROM countries WHERE code = 'FI'));

-- Poland
INSERT INTO timezones (name, country_id) VALUES ('Europe/Warsaw', (SELECT id FROM countries WHERE code = 'PL'));

-- Russia
INSERT INTO timezones (name, country_id) VALUES ('Europe/Moscow', (SELECT id FROM countries WHERE code = 'RU'));

-- South Korea
INSERT INTO timezones (name, country_id) VALUES ('Asia/Seoul', (SELECT id FROM countries WHERE code = 'KR'));

-- Singapore
INSERT INTO timezones (name, country_id) VALUES ('Asia/Singapore', (SELECT id FROM countries WHERE code = 'SG'));

-- United Arab Emirates
INSERT INTO timezones (name, country_id) VALUES ('Asia/Dubai', (SELECT id FROM countries WHERE code = 'AE'));

-- Saudi Arabia
INSERT INTO timezones (name, country_id) VALUES ('Asia/Riyadh', (SELECT id FROM countries WHERE code = 'SA'));

-- Turkey
INSERT INTO timezones (name, country_id) VALUES ('Europe/Istanbul', (SELECT id FROM countries WHERE code = 'TR'));

-- Argentina
INSERT INTO timezones (name, country_id) VALUES ('America/Buenos_Aires', (SELECT id FROM countries WHERE code = 'AR'));

-- Chile
INSERT INTO timezones (name, country_id) VALUES ('America/Santiago', (SELECT id FROM countries WHERE code = 'CL'));

-- Colombia
INSERT INTO timezones (name, country_id) VALUES ('America/Bogota', (SELECT id FROM countries WHERE code = 'CO'));

-- Peru
INSERT INTO timezones (name, country_id) VALUES ('America/Lima', (SELECT id FROM countries WHERE code = 'PE'));

-- New Zealand
INSERT INTO timezones (name, country_id) VALUES ('Pacific/Auckland', (SELECT id FROM countries WHERE code = 'NZ'));

-- Ireland
INSERT INTO timezones (name, country_id) VALUES ('Europe/Dublin', (SELECT id FROM countries WHERE code = 'IE'));

-- Switzerland
INSERT INTO timezones (name, country_id) VALUES ('Europe/Zurich', (SELECT id FROM countries WHERE code = 'CH'));

-- Austria
INSERT INTO timezones (name, country_id) VALUES ('Europe/Vienna', (SELECT id FROM countries WHERE code = 'AT'));

-- Belgium
INSERT INTO timezones (name, country_id) VALUES ('Europe/Brussels', (SELECT id FROM countries WHERE code = 'BE'));

-- Portugal
INSERT INTO timezones (name, country_id) VALUES ('Europe/Lisbon', (SELECT id FROM countries WHERE code = 'PT'));

-- Greece
INSERT INTO timezones (name, country_id) VALUES ('Europe/Athens', (SELECT id FROM countries WHERE code = 'GR'));

-- Czech Republic
INSERT INTO timezones (name, country_id) VALUES ('Europe/Prague', (SELECT id FROM countries WHERE code = 'CZ'));

-- Romania
INSERT INTO timezones (name, country_id) VALUES ('Europe/Bucharest', (SELECT id FROM countries WHERE code = 'RO'));

-- Hungary
INSERT INTO timezones (name, country_id) VALUES ('Europe/Budapest', (SELECT id FROM countries WHERE code = 'HU'));

-- Ukraine
INSERT INTO timezones (name, country_id) VALUES ('Europe/Kiev', (SELECT id FROM countries WHERE code = 'UA'));

-- Thailand
INSERT INTO timezones (name, country_id) VALUES ('Asia/Bangkok', (SELECT id FROM countries WHERE code = 'TH'));

-- Vietnam
INSERT INTO timezones (name, country_id) VALUES ('Asia/Ho_Chi_Minh', (SELECT id FROM countries WHERE code = 'VN'));

-- Indonesia
INSERT INTO timezones (name, country_id) VALUES ('Asia/Jakarta', (SELECT id FROM countries WHERE code = 'ID'));

-- Malaysia
INSERT INTO timezones (name, country_id) VALUES ('Asia/Kuala_Lumpur', (SELECT id FROM countries WHERE code = 'MY'));

-- Philippines
INSERT INTO timezones (name, country_id) VALUES ('Asia/Manila', (SELECT id FROM countries WHERE code = 'PH'));

-- Pakistan
INSERT INTO timezones (name, country_id) VALUES ('Asia/Karachi', (SELECT id FROM countries WHERE code = 'PK'));

-- Bangladesh
INSERT INTO timezones (name, country_id) VALUES ('Asia/Dhaka', (SELECT id FROM countries WHERE code = 'BD'));

-- =====================
-- ENTITLEMENTS
-- =====================
INSERT INTO entitlements (name, description)
VALUES ('Starter', 'Email support with 2 business day response');

INSERT INTO entitlements (name, description)
VALUES ('Business', 'Priority support with 1 business day response');

INSERT INTO entitlements (name, description)
VALUES ('Enterprise', '24/7 support with SLA and dedicated TAM');

-- =====================
-- VERSIONS
-- =====================
INSERT INTO versions (name, date, entitlement_id)
SELECT '1.0.0', CURRENT_DATE, e.id
FROM entitlements e;

INSERT INTO versions (name, date, entitlement_id)
SELECT '1.0.1', CURRENT_DATE, e.id
FROM entitlements e;

INSERT INTO versions (name, date, entitlement_id)
SELECT '1.0.2', CURRENT_DATE, e.id
  FROM entitlements e;

INSERT INTO versions (name, date, entitlement_id)
SELECT '1.0.3', CURRENT_DATE, e.id
  FROM entitlements e;

-- =====================
-- ENTITLEMENT LEVELS
-- =====================
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Starter' AND s.name = 'Critical';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Starter' AND s.name = 'Escalate';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Starter' AND s.name = 'Normal';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Business' AND s.name = 'Critical';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Business' AND s.name = 'Escalate';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Business' AND s.name = 'Normal';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Enterprise' AND s.name = 'Critical';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Enterprise' AND s.name = 'Escalate';
INSERT INTO entitlement_support_levels (entitlement_id, support_level_id)
SELECT e.id, s.id
FROM entitlements e, support_levels s
WHERE e.name = 'Enterprise' AND s.name = 'Normal';

UPDATE tickets t
SET affects_version_id = (
    SELECT v.id
    FROM versions v
    JOIN company_entitlements ce ON ce.entitlement_id = v.entitlement_id
    WHERE ce.id = t.company_entitlement_id AND v.name = '1.0.0'
    ORDER BY v.id
    LIMIT 1
)
WHERE t.company_entitlement_id IS NOT NULL;

-- =====================
-- CATEGORIES
-- =====================
INSERT INTO categories (name, description, is_default)
VALUES ('Feature', 'Feature requests', false);
INSERT INTO categories (name, description, is_default)
VALUES ('Bug', 'Bug reports', false);
INSERT INTO categories (name, description, is_default)
VALUES ('Question', 'General questions', true);

-- =====================
-- ARTICLES
-- =====================
INSERT INTO articles (title, tags, body)
VALUES ('Getting Started Guide',
        'guide, onboarding',
        '## Welcome to billetsys

- Open a ticket from the Tickets menu
- Use Markdown in messages
- Attach files with the attachment picker');
