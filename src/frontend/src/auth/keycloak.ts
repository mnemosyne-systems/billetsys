/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import Keycloak from "keycloak-js";
import { loadFrontendConfig } from "./runtimeConfig";
import type { FrontendConfig } from "./runtimeConfig";

let keycloakPromise: Promise<Keycloak> | null = null;

function createKeycloak(config: FrontendConfig): Keycloak {
  return new Keycloak({
    url: config.keycloakUrl,
    realm: config.keycloakRealm,
    clientId: config.keycloakClientId,
  });
}

export function getKeycloak(): Promise<Keycloak> {
  if (!keycloakPromise) {
    keycloakPromise = loadFrontendConfig()
      .then(createKeycloak)
      .catch((error) => {
        keycloakPromise = null;
        throw error;
      });
  }
  return keycloakPromise;
}

export function resetKeycloak(): void {
  keycloakPromise = null;
}

export function resetPasswordUrl(keycloak: Keycloak): string {
  const params = new URLSearchParams({ client_id: keycloak.clientId ?? "" });
  return `${keycloak.authServerUrl}/realms/${keycloak.realm}/login-actions/reset-credentials?${params}`;
}
