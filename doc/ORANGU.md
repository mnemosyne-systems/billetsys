# orangu assistance

billetsys can use [orangu-server](https://github.com/mnemosyne-systems/orangu)
for general support questions, ticket summaries and suggested replies. It is
optional and disabled by default. No model is downloaded or started by billetsys.

Start orangu-server with a chat-capable GGUF model following its
[server guide](https://github.com/mnemosyne-systems/orangu/blob/main/doc/SERVER.md).
The API normally listens on `http://localhost:8100` (the web console on port 8200
is a separate service and must not be used as the endpoint).

Configure the billetsys backend environment and restart it:

```sh
ORANGU_ENDPOINT=http://localhost:8100
# Optional: needed when the server requires an API key
ORANGU_API_KEY=your-server-key
# Optional: uncomment to select a virtual model or coordinator role
# ORANGU_MODEL=handbook
```

Setting `ORANGU_ENDPOINT` enables the assistant. `ORANGU_ENDPOINT` accepts the
server root or a URL ending in `/v1`. Use a trusted server and HTTPS when
traffic crosses an untrusted network. Keep the API key in the backend
environment, never in frontend variables.

### Virtual GGUF models

Create the virtual GGUF and configure its sources on the orangu server using
the [virtual models guide](https://github.com/mnemosyne-systems/orangu/blob/main/doc/manual/en/55-virtual.md).
Start orangu-server with the virtual model's base model. Check the published
ID in `GET /v1/models` and set `ORANGU_MODEL` to that ID, for example
`handbook` for `handbook.gguf`. billetsys sends it in the chat request's
`model` field. The standalone server uses the base model for an unset or
unrecognized ID, so verify the ID before relying on its sources.

Both general chat and ticket assistance use the configured model. orangu can
retrieve from its configured sources independently of billetsys ticket access.
Attach only sources that every billetsys user with assistant access may read,
such as a shared support handbook. Keep private tickets and restricted data
out of those shared sources. billetsys still applies ticket and private-message
access checks to the context it sends for a specific ticket.

Authenticated users see **Ask orangu** in the header, and ticket detail pages
also offer **Ask about this ticket**. Both open the floating assistant window,
which stays open beside the page and automatically tracks the context of the
ticket currently open (with an option to include or exclude that ticket).
Ticket assistance sends the title, status and up to 16000 characters of the
newest messages visible to the signed-in user. Existing ticket access and
private-message audience checks apply on every request. Attachments, other
tickets and account details are excluded. Questions are limited to 4000
characters; generation is limited to 1024 tokens and 60 seconds.

Inference runs asynchronously so waiting for orangu does not occupy the REST worker
pool or a database transaction. Each account may have one inference request in
flight across its tabs and ticket/general chats. An overlapping request returns
HTTP 429 immediately. Each billetsys instance accepts at most eight concurrent
inference requests across accounts; when full it returns HTTP 503 without queueing.
Admission is released on completion, errors and timeout. Closing the caller's
connection does not free admission before the upstream request finishes. These
limits apply per instance, not across replicas.

The window explains what will be sent before the user submits a question.
Follow-up questions include the latest two exchanges, subject to a 24000-character
history limit. Chats are held only in page memory and clear automatically when
switching tickets or selecting **New chat**. orangu may process or retain data
according to its deployment configuration. Generated text is shown as plain
text, is never automatically posted to a ticket, and must be reviewed by the
user before use.

The backend calls `POST /v1/chat/completions` with `stream: false` and reads
`choices[0].message.content`. Disabled or unavailable inference returns HTTP 503
without exposing upstream diagnostics or credentials. Disable the integration
again by unsetting or clearing `ORANGU_ENDPOINT`; normal ticket operations do
not depend on it.

## Development checks

```sh
mvn -B test
npm --prefix src/frontend ci
npm --prefix src/frontend run check
npm --prefix src/frontend run build
```

`OranguApiResourceTest` uses a local HTTP fixture, so the tests require neither
an orangu installation nor a model. It verifies the wire format and credentials,
virtual model selection, conversation validation, ticket access, message
visibility and error handling.
It also holds fixture responses open to verify overlapping-account rejection,
independent accounts, global capacity, cancellation and admission reuse.
`OranguDisabledTest` verifies the default configuration.
