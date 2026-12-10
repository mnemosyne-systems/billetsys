\newpage

# Password Reset

Passwords are managed by **Keycloak**. billetsys does not store or reset passwords itself.

## Forgotten password

1. Click **Forgot your password?** on the Keycloak sign-in page.
2. Enter your username or email address.
3. Keycloak sends a time-limited reset link to your email address.
4. Open the link and choose a new password on Keycloak's **Update Password** page.

## Changing your password

Signed-in users change their password from **Profile**, which opens Keycloak's **Update Password**
page.

## Administration

Password reset is configured in the Keycloak realm, see `contrib/keycloak/README.md`:

- `KEYCLOAK_ENABLE_RESET_PASSWORD=true` shows the **Forgot your password?** link.
- Keycloak sends the reset emails, so SMTP must be configured in Keycloak (`KEYCLOAK_MAIL_*` in
  `contrib/keycloak/.env-keycloak`), or in the realm's **Email** settings in the Keycloak
  administration console.

Administrators can also reset a password from the Keycloak administration console under
**Users** > *user* > **Credentials**.
