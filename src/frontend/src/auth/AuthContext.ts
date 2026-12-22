/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { createContext } from "react";
import type Keycloak from "keycloak-js";

export interface AuthContextType {
  keycloak: Keycloak;
  authenticated: boolean;
  initialized: boolean;
}

export const AuthContext = createContext<AuthContextType | undefined>(
  undefined,
);
