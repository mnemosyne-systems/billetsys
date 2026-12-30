/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import React, { useEffect, useRef, useState } from "react";
import type Keycloak from "keycloak-js";
import i18n from "../i18n";
import { TranslatedText } from "../i18n/TranslatedText";
import { AuthContext } from "./AuthContext";
import { getKeycloak, resetKeycloak } from "./keycloak";
import { Button } from "../components/ui/button";

let bootstrapPromise: Promise<{
  keycloak: Keycloak;
  authenticated: boolean;
}> | null = null;

const initializeKeycloak = () => {
  if (!bootstrapPromise) {
    bootstrapPromise = getKeycloak()
      .then(async (keycloak) => {
        const authenticated = await keycloak.init({
          onLoad: "check-sso",
          checkLoginIframe: false,
        });
        return { keycloak, authenticated: Boolean(authenticated) };
      })
      .catch((error) => {
        bootstrapPromise = null;
        resetKeycloak();
        throw error;
      });
  }
  return bootstrapPromise;
};

function isSameOrigin(url: string): boolean {
  if (!url) {
    return false;
  }
  try {
    return new URL(url, window.location.href).origin === window.location.origin;
  } catch {
    return false;
  }
}

export const AuthProvider = ({ children }: { children: React.ReactNode }) => {
  const [keycloak, setKeycloak] = useState<Keycloak | null>(null);
  const [authenticated, setAuthenticated] = useState(false);
  const [initialized, setInitialized] = useState(false);
  const [bootstrapError, setBootstrapError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);
  const keycloakRef = useRef<Keycloak | null>(null);

  useEffect(() => {
    let active = true;
    let intervalId: ReturnType<typeof setInterval> | undefined;

    const initKeycloak = async () => {
      setBootstrapError(null);

      // Check parameters before Keycloak init clears them
      const hash = window.location.hash || "";
      const search = window.location.search || "";
      if (
        (hash.includes("kc_action=UPDATE_PASSWORD") &&
          hash.includes("kc_action_status=success")) ||
        (search.includes("kc_action=UPDATE_PASSWORD") &&
          search.includes("kc_action_status=success"))
      ) {
        sessionStorage.setItem("password_update_success", "true");
      }

      try {
        const result = await initializeKeycloak();

        if (!active) return;

        keycloakRef.current = result.keycloak;
        setKeycloak(result.keycloak);
        setAuthenticated(result.authenticated);
        setInitialized(true);

        if (result.authenticated) {
          // Token refresh loop every 15s
          intervalId = setInterval(() => {
            result.keycloak
              .updateToken(30)
              .then((refreshed: boolean) => {
                if (refreshed) {
                  console.log("Token refreshed");
                }
              })
              .catch(() => {
                console.error("Failed to refresh token");
                result.keycloak.logout();
              });
          }, 15000);
        }
      } catch (err) {
        console.error("Keycloak initialization failed:", err);
        if (active) {
          setBootstrapError(
            i18n.t(
              "Unable to load authentication configuration. Check the server settings and try again.",
            ),
          );
        }
      }
    };

    void initKeycloak();

    return () => {
      active = false;
      if (intervalId) {
        clearInterval(intervalId);
      }
    };
  }, [attempt]);

  // Globally patch fetch once Keycloak is configured
  useEffect(() => {
    const originalFetch = window.fetch;
    window.fetch = async (input, init) => {
      let requestInit = init || {};
      const keycloak = keycloakRef.current;
      const url =
        typeof input === "string"
          ? input
          : input instanceof Request
            ? input.url
            : input instanceof URL
              ? input.href
              : "";

      // Attach the Bearer token to every same-origin request, not just
      // /api/*. The HTML form endpoints (/users, /tickets, /user/tickets,
      // …), report exports (/reports/*), and alarm/RSS routes also require
      // JWT auth since the backend no longer reads session cookies. Dev
      // runs through Quarkus Quinoa on :8080 (reverse-proxying to Vite),
      // so all frontend requests are same-origin relative paths.
      // Conservative rules: skip cross-origin requests, never overwrite an
      // explicit Authorization header, and omit the header when no token
      // is available.
      if (isSameOrigin(url)) {
        // Merge headers from a Request object with init headers (init
        // wins) so an explicit Authorization header is never overwritten.
        const headers = new Headers(
          input instanceof Request ? input.headers : undefined,
        );
        new Headers(requestInit.headers).forEach((value, key) => {
          headers.set(key, value);
        });

        if (!headers.has("Authorization") && keycloak?.token) {
          try {
            await keycloak.updateToken(30);
          } catch (err) {
            console.error("Token refresh failed during fetch intercept", err);
          }

          if (keycloak.token) {
            headers.set("Authorization", `Bearer ${keycloak.token}`);
            requestInit = {
              ...requestInit,
              headers,
            };
          }
        }
      }

      return originalFetch(input, requestInit);
    };

    return () => {
      window.fetch = originalFetch;
    };
  }, []);

  if (bootstrapError) {
    return (
      <div className="flex items-center justify-center min-h-screen bg-background">
        <div className="max-w-md space-y-4 px-6 text-center">
          <p className="font-medium text-destructive">{bootstrapError}</p>
          <Button
            type="button"
            onClick={() => setAttempt((value) => value + 1)}
          >
            <TranslatedText text="Retry" />
          </Button>
        </div>
      </div>
    );
  }

  if (!initialized || !keycloak) {
    return (
      <div className="flex items-center justify-center min-h-screen bg-background">
        <div className="text-center space-y-4">
          <div className="animate-spin rounded-full h-12 w-12 border-t-2 border-b-2 border-primary mx-auto"></div>
          <p className="text-muted-foreground">
            <TranslatedText text="Initializing secure session..." />
          </p>
        </div>
      </div>
    );
  }

  return (
    <AuthContext.Provider value={{ keycloak, authenticated, initialized }}>
      {children}
    </AuthContext.Provider>
  );
};
export default AuthProvider;
