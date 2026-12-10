# Email integration

This project uses Quarkus Mailer (`quarkus-mailer`) for outgoing notifications, a multipart endpoint for incoming email ingestion, and mailbox polling for pulling messages from IMAP/POP3 mailboxes.

## Configuration

Set these base properties (or environment variables):

```properties
ticket.mailer.from=${MAIL_FROM:no-reply@billetsys.local}
quarkus.mailer.mock=${MAIL_MOCK:true}
%test.quarkus.mailer.mock=true
ticket.mail.incoming.enabled=${MAIL_INCOMING_ENABLED:false}
ticket.mail.incoming.token=${MAIL_INCOMING_TOKEN:}
```

- `ticket.mailer.from` is the sender address.
- `quarkus.mailer.mock=true` enables the Quarkus mock tester mailbox (default for local/runtime in this project).
- `ticket.mail.incoming.enabled` turns on `POST /mail/incoming`; it is off by default.
- `ticket.mail.incoming.token` is the secret callers must send; the endpoint stays off without it.

### SMTP configuration (real email delivery)

To deliver outbound notifications, configure real SMTP. The mock mailer (`quarkus.mailer.mock=true`) does not send email.

```properties
quarkus.mailer.mock=false
ticket.mailer.from=no-reply@example.com
quarkus.mailer.host=smtp.example.com
quarkus.mailer.port=587
quarkus.mailer.username=your-email@example.com
quarkus.mailer.password=your-secure-password
quarkus.mailer.start-tls=REQUIRED
quarkus.mailer.auth-methods=PLAIN LOGIN
```

Inject credentials through environment variables rather than committing them. Password reset emails are sent by Keycloak, which has its own SMTP settings (`KEYCLOAK_MAIL_*` in `contrib/keycloak/.env-keycloak`).

### Mailbox polling configuration

To pull messages from a mailbox and turn them into ticket updates, configure:

```properties
ticket.mailbox.enabled=true
ticket.mailbox.poll-interval=5m
ticket.mailbox.protocol=imap
ticket.mailbox.host=mail.example.com
ticket.mailbox.port=993
ticket.mailbox.username=${MAILBOX_USERNAME}
ticket.mailbox.password=${MAILBOX_PASSWORD}
ticket.mailbox.folder=INBOX
ticket.mailbox.ssl=true
ticket.mailbox.starttls=false
ticket.mailbox.unread-only=true
ticket.mailbox.delete-after-process=false
```

Notes:
- `ticket.mailbox.enabled=true` turns on scheduled mailbox polling.
- `ticket.mailbox.protocol` supports standard Jakarta Mail store protocols such as `imap`, `imaps`, `pop3`, or `pop3s`.
- `ticket.mailbox.unread-only=true` means only unseen messages are pulled.
- `ticket.mailbox.delete-after-process=true` can be used if processed messages should be removed from the mailbox after successful ingestion.
- Keep mailbox credentials in environment variables or secrets, not in committed files.

## Outgoing notifications

Notifications are sent to all users on the ticket:
- Requester (User/Superuser)
- TAM users assigned to the ticket
- Support users assigned to the ticket

Emails are sent on:
- Ticket status changes
- New ticket messages (including replies and incoming-email-created messages)

If a message has attachments, the same attachments are included in outgoing emails.

Outgoing email format is controlled per user through the profile preference:
- `HTML + Plain text` sends multipart email with both bodies.
- `HTML only` sends only the HTML body.
- `Plain text only` sends only the text body.

Password reset emails use the same per-user preference.

## Incoming email

Incoming messages are accepted at:

`POST /mail/incoming` (multipart/form-data)

The endpoint is disabled by default. To enable it, set a long random token:

```bash
export MAIL_INCOMING_ENABLED=true
export MAIL_INCOMING_TOKEN=$(openssl rand -hex 32)
```

Callers must send `Authorization: Bearer <token>`. The token is checked before the request body is
read:
- disabled, or enabled without a token: `404 Not Found`
- missing or wrong token: `401 Unauthorized`, nothing is saved
- valid token: `202 Accepted` with an empty body, whether the mail was processed or ignored, so the
  response does not reveal which senders are known

Supported fields:
- `from` (email address)
- `subject`
- `body`
- `attachments` (0..N files)

Behavior:
- If subject contains a ticket token in the format `[A-00001]`, the body is appended as a message to that ticket.
- If no token exists in subject, a new ticket is created and the body is saved as the first message.
- Incoming email attachments are saved as message attachments.
- Incoming email is processed only when `From` resolves to a known user.
- If a ticket token is provided, `From` must belong to that ticket/company context; otherwise the mail is ignored.
- If no ticket token is provided, the sender must belong to a company; ticket creation uses that company.
- Unknown sender or sender/ticket mismatch is ignored and logged at warning level.
- `From` is not verified; only give the token to a mail gateway you trust to set it.

The same ingestion logic is reused by mailbox polling:
- The mailbox reader pulls messages from the configured folder.
- The first `From:` address is used to resolve the sender and therefore the company context.
- A subject token such as `[A-00005]` is used to find the existing ticket.
- If no subject token exists, the message creates a new ticket for the sender's company.
- Successfully processed mailbox messages are marked seen, and can optionally be deleted after processing.

## Testing

### 1) Start the app in mock mode

Use default config (`quarkus.mailer.mock=true`), set `MAIL_INCOMING_ENABLED=true` and
`MAIL_INCOMING_TOKEN` as above, and start Quarkus normally.

### 2) Post an incoming email to an existing ticket

Replace `A-00001` with an actual ticket name:

```bash
curl -X POST http://localhost:8080/mail/incoming \
  -H "Authorization: Bearer $MAIL_INCOMING_TOKEN" \
  -F 'from=user1@mnemosyne-systems.ai' \
  -F 'subject=[A-00001] Re: update from email' \
  -F 'body=Message from incoming email' \
  -F 'attachments=@/tmp/example.txt;type=text/plain'
```

Expected result:
- HTTP `202`
- message added to that ticket
- attachment visible on the new message

### 3) Post an incoming email without ticket token

```bash
curl -X POST http://localhost:8080/mail/incoming \
  -H "Authorization: Bearer $MAIL_INCOMING_TOKEN" \
  -F 'from=user1@mnemosyne-systems.ai' \
  -F 'subject=Need help with my account' \
  -F 'body=Please create a ticket from this email'
```

Expected result:
- HTTP `202`
- a new ticket is created
- body becomes the first message on that ticket

Without the `Authorization` header, or with a wrong token, both requests return `401` and nothing
is saved.

### 4) Validate outgoing notifications

In mock mode, Quarkus logs outgoing mails in the app log.  
After each incoming request above, verify a corresponding `Sending email ...` entry appears.

## Email templates

Templates are Qute files in:

- `src/main/resources/templates/mail/ticket-change-subject.txt`
- `src/main/resources/templates/mail/ticket-change-body.txt`
- `src/main/resources/templates/mail/ticket-change-body.html`

Edit these files to customize email format without changing Java code.

Available data keys:
- `ticket`
- `message` (null for status-only updates)
- `eventType` (`Message` or `Status`)
- `actorName`
- `previousStatus`
- `currentStatus`
