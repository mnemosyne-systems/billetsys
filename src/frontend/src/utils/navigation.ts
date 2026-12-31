/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import type { Role, Session, SessionNavigationLink } from "../types/app";

export interface TicketShortcutPaths {
  active: string;
  open: string;
  closed: string;
  create: string;
}

export function headerNavigation(
  session: Session | null,
): SessionNavigationLink[] {
  const navigation = Array.isArray(session?.navigation)
    ? session.navigation
    : [];
  const role = session?.role;

  if (role === "admin") {
    return [];
  }

  if (role === "support") {
    return filterNavigation(navigation, [
      "Tickets",
      "Articles",
      "Users",
      "Availability",
    ]);
  }

  if (role === "superuser" || role === "tam") {
    return filterNavigation(navigation, [
      "Tickets",
      "Articles",
      "Reports",
      "Users",
      "Availability",
    ]);
  }

  if (role === "user") {
    return filterNavigation(navigation, [
      "Tickets",
      "Articles",
      "External",
      "Availability",
    ]);
  }

  return navigation.filter((link) => link.label !== "Profile");
}

export function filterNavigation(
  navigation: SessionNavigationLink[],
  labels: string[],
): SessionNavigationLink[] {
  const allowed = new Set(labels);
  const filtered = navigation.filter((link) => allowed.has(link.label));
  return labels.flatMap(
    (label) => filtered.find((link) => link.label === label) || [],
  );
}

export function orderedNavigation(
  navigation: SessionNavigationLink[] | null | undefined,
  labels: string[],
): SessionNavigationLink[] {
  if (!Array.isArray(navigation)) {
    return [];
  }
  const linksByLabel = new Map(navigation.map((link) => [link.label, link]));
  return labels
    .map((label) => linksByLabel.get(label))
    .filter((link): link is SessionNavigationLink => Boolean(link));
}

export function ticketCountsApiPath(role?: Role): string {
  if (role === "support") {
    return "/api/support/tickets";
  }
  if (role === "superuser") {
    return "/api/superuser/tickets";
  }
  if (role === "tam" || role === "user") {
    return "/api/user/tickets";
  }
  return "";
}

export function ticketLabelForRole(
  role: Role | undefined,
  assignedCount: number,
  openCount: number,
  ticketsLabel = "Tickets",
): string {
  if (
    role === "support" ||
    role === "superuser" ||
    role === "tam" ||
    role === "user"
  ) {
    return `${ticketsLabel} (${assignedCount}/${openCount})`;
  }
  return ticketsLabel;
}

export function isRoleTicketRoute(
  role: Role | undefined,
  pathname: string,
): boolean {
  if (role === "support") {
    return pathname.startsWith("/support/tickets");
  }
  if (role === "superuser") {
    return pathname.startsWith("/superuser/tickets");
  }
  if (role === "tam" || role === "user") {
    return pathname.startsWith("/user/tickets");
  }
  return pathname === "/tickets";
}

export function showRoleTicketAlarm(role?: Role): boolean {
  return (
    role === "support" ||
    role === "superuser" ||
    role === "tam" ||
    role === "user"
  );
}

export function advancedSearchPath(role?: Role): string | null {
  if (role === "support") {
    return "/support/tickets/search";
  }
  if (role === "superuser") {
    return "/superuser/tickets/search";
  }
  if (role === "tam" || role === "user") {
    return "/user/tickets/search";
  }
  return null;
}

export function ticketShortcutPaths(role?: Role): TicketShortcutPaths | null {
  if (role === "support") {
    return {
      active: "/support/tickets",
      open: "/support/tickets/open",
      closed: "/support/tickets/closed",
      create: "/support/tickets/new",
    };
  }
  if (role === "superuser") {
    return {
      active: "/superuser/tickets",
      open: "/superuser/tickets/open",
      closed: "/superuser/tickets/closed",
      create: "/superuser/tickets/new",
    };
  }
  if (role === "tam" || role === "user") {
    return {
      active: "/user/tickets",
      open: "/user/tickets/open",
      closed: "/user/tickets/closed",
      create: "/user/tickets/new",
    };
  }
  return null;
}

export function safeExternalUrl(href?: string | null): string | undefined {
  if (!href) {
    return undefined;
  }
  const candidate = href.trim();
  if (!candidate) {
    return undefined;
  }
  try {
    const url = new URL(candidate);
    if (url.protocol === "http:" || url.protocol === "https:") {
      return url.toString();
    }
  } catch {
    return undefined;
  }
  return undefined;
}
