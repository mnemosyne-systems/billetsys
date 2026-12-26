/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import i18n from "../i18n";
import { useEffect, useState } from "react";
import type { AsyncState } from "../types/app";

type JsonResult<T> = { data: T } | { unauthorized: true } | { forbidden: true };

interface JsonSnapshot<T> extends AsyncState<T> {
  url: string | null;
  resetKey?: string | number;
}

export interface UseJsonOptions {
  keepPreviousData?: boolean;
  resetKey?: string | number;
}

function emptyState<T>(): AsyncState<T> {
  return {
    loading: false,
    error: "",
    unauthorized: false,
    forbidden: false,
    empty: true,
    data: null,
  };
}

function loadingState<T>(): AsyncState<T> {
  return {
    loading: true,
    error: "",
    unauthorized: false,
    forbidden: false,
    empty: false,
    data: null,
  };
}

export function resolvePendingJsonState<T>(
  snapshot: JsonSnapshot<T>,
  options: UseJsonOptions,
): AsyncState<T> {
  if (
    options.keepPreviousData &&
    snapshot.data !== null &&
    snapshot.resetKey === options.resetKey
  ) {
    return { ...loadingState<T>(), data: snapshot.data };
  }
  return loadingState<T>();
}

export function resolveFailedJsonState<T>(
  snapshot: JsonSnapshot<T>,
  url: string,
  message: string,
  options: UseJsonOptions,
): JsonSnapshot<T> {
  const preserveData =
    options.keepPreviousData &&
    snapshot.data !== null &&
    snapshot.resetKey === options.resetKey;
  return {
    url,
    resetKey: options.resetKey,
    loading: false,
    error: message,
    unauthorized: false,
    forbidden: false,
    empty: false,
    data: preserveData ? snapshot.data : null,
  };
}

export default function useJson<T>(
  url: string | null,
  options: UseJsonOptions = {},
): AsyncState<T> {
  const { keepPreviousData = false, resetKey } = options;
  const [state, setState] = useState<JsonSnapshot<T>>({
    url: null,
    resetKey,
    ...emptyState<T>(),
  });

  useEffect(() => {
    if (!url) {
      return undefined;
    }

    let active = true;

    // Auth comes from AuthProvider's patched window.fetch, which attaches
    // the Bearer token to same-origin requests.
    fetch(url, { credentials: "same-origin", cache: "no-store" })
      .then(async (response) => {
        if (response.status === 401) {
          return { unauthorized: true } as JsonResult<T>;
        }
        if (response.status === 403) {
          return { forbidden: true } as JsonResult<T>;
        }
        if (!response.ok) {
          const contentType = response.headers.get("content-type") || "";
          if (contentType.includes("text/plain")) {
            const body = (await response.text()).trim();
            if (body) {
              throw new Error(body);
            }
          }
          throw new Error(i18n.t("Unable to load {{url}}", { url }));
        }
        const data = (await response.json()) as T;
        return { data };
      })
      .then((result: JsonResult<T>) => {
        if (!active) {
          return;
        }
        if ("unauthorized" in result) {
          setState({
            url,
            resetKey,
            loading: false,
            error: "",
            unauthorized: true,
            forbidden: false,
            empty: false,
            data: null,
          });
          return;
        }
        if ("forbidden" in result) {
          setState({
            url,
            resetKey,
            loading: false,
            error: "",
            unauthorized: false,
            forbidden: true,
            empty: false,
            data: null,
          });
          return;
        }
        const items = (result.data as { items?: unknown[] } | null)?.items;
        const isEmptyList = Array.isArray(items) && items.length === 0;
        setState({
          url,
          resetKey,
          loading: false,
          error: "",
          unauthorized: false,
          forbidden: false,
          empty: isEmptyList,
          data: result.data,
        });
      })
      .catch((error: unknown) => {
        if (active) {
          const message =
            error instanceof Error
              ? error.message
              : i18n.t("Unable to load {{url}}", { url });
          setState((current) =>
            resolveFailedJsonState(current, url, message, {
              keepPreviousData,
              resetKey,
            }),
          );
        }
      });

    return () => {
      active = false;
    };
  }, [url, keepPreviousData, resetKey]);

  if (!url) {
    return emptyState<T>();
  }

  if (state.url !== url || state.resetKey !== resetKey) {
    return resolvePendingJsonState(state, { keepPreviousData, resetKey });
  }

  return state;
}
