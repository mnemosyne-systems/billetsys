/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

const FRONTEND_CONFIG_URL = "/api/public/frontend-config";

export interface FrontendConfig {
  keycloakUrl: string;
  keycloakRealm: string;
  keycloakClientId: string;
}

function invalidConfig(message: string): Error {
  return new Error(`Invalid frontend configuration: ${message}`);
}

function requiredString(value: unknown, field: string): string {
  if (typeof value !== "string" || !value.trim()) {
    throw invalidConfig(`${field} must be a non-empty string`);
  }
  return value.trim();
}

export function parseFrontendConfig(value: unknown): FrontendConfig {
  if (!value || typeof value !== "object") {
    throw invalidConfig("expected an object");
  }

  const config = value as Record<string, unknown>;
  const keycloakUrl = requiredString(config.keycloakUrl, "keycloakUrl");
  const keycloakRealm = requiredString(config.keycloakRealm, "keycloakRealm");
  const keycloakClientId = requiredString(
    config.keycloakClientId,
    "keycloakClientId",
  );

  let parsedUrl: URL;
  try {
    parsedUrl = new URL(keycloakUrl);
  } catch {
    throw invalidConfig("keycloakUrl must be an http or https URL");
  }
  if (parsedUrl.protocol !== "http:" && parsedUrl.protocol !== "https:") {
    throw invalidConfig("keycloakUrl must be an http or https URL");
  }

  return { keycloakUrl, keycloakRealm, keycloakClientId };
}

function developmentFallbackConfig(): FrontendConfig {
  return parseFrontendConfig({
    keycloakUrl: import.meta.env.VITE_KEYCLOAK_URL || "http://localhost:8180",
    keycloakRealm: import.meta.env.VITE_KEYCLOAK_REALM || "billetsys",
    keycloakClientId:
      import.meta.env.VITE_KEYCLOAK_CLIENT_ID || "billetsys-frontend",
  });
}

async function fetchFrontendConfig(): Promise<FrontendConfig> {
  let response: Response;
  try {
    response = await fetch(FRONTEND_CONFIG_URL, { cache: "no-store" });
  } catch (error) {
    if (import.meta.env.DEV) {
      return developmentFallbackConfig();
    }
    throw new Error("Unable to load frontend configuration.", {
      cause: error,
    });
  }

  if (!response.ok) {
    if (import.meta.env.DEV) {
      return developmentFallbackConfig();
    }
    throw new Error(
      `Unable to load frontend configuration (status ${response.status}).`,
    );
  }

  return parseFrontendConfig(await response.json());
}

let configPromise: Promise<FrontendConfig> | null = null;

export function loadFrontendConfig(): Promise<FrontendConfig> {
  if (!configPromise) {
    configPromise = fetchFrontendConfig().catch((error) => {
      configPromise = null;
      throw error;
    });
  }
  return configPromise;
}
