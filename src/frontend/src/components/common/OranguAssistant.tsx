/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type FormEvent,
  type ReactNode,
} from "react";
import { useLocation } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { XIcon } from "lucide-react";
import { TranslatedText } from "../../i18n/TranslatedText";
import type { Id } from "../../types/app";
import useJson from "../../hooks/useJson";
import { postJson } from "../../utils/api";
import { Button } from "../ui/button";
import { Textarea } from "../ui/textarea";

interface Turn {
  role: "user" | "assistant";
  content: string;
}

export interface OranguTicketContext {
  id: Id;
  name?: string;
  title?: string;
}

interface OranguContextValue {
  enabled: boolean;
  open: boolean;
  openAssistant: (useTicketContext?: boolean) => void;
  closeAssistant: () => void;
  toggleAssistant: () => void;
  activeTicketId?: number;
  activeTicketLabel?: string;
  includeTicket: boolean;
  setIncludeTicket: (value: boolean) => void;
  setTicketContext: (context: OranguTicketContext | null) => void;
}

const OranguContext = createContext<OranguContextValue>({
  enabled: false,
  open: false,
  openAssistant: () => {},
  closeAssistant: () => {},
  toggleAssistant: () => {},
  includeTicket: true,
  setIncludeTicket: () => {},
  setTicketContext: () => {},
});

export function ticketIdFromPath(pathname: string): number | undefined {
  const match = /^\/(?:support|user|superuser)\/tickets\/(\d+)(?:\/|$)/.exec(
    pathname,
  );
  if (!match) return undefined;
  const parsed = Number(match[1]);
  return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : undefined;
}

export function OranguAssistantProvider({
  enabled: queryStatus = true,
  children,
}: {
  enabled?: boolean;
  children: ReactNode;
}) {
  const location = useLocation();
  const status = useJson<{ enabled: boolean }>(
    queryStatus ? "/api/orangu" : null,
  );
  const enabled = queryStatus && Boolean(status.data?.enabled);
  const [open, setOpen] = useState(false);
  const [ticketContext, setTicketContext] =
    useState<OranguTicketContext | null>(null);
  const routeTicketId = ticketIdFromPath(location.pathname);

  const activeTicketId = useMemo(() => {
    if (routeTicketId !== undefined) return routeTicketId;
    if (ticketContext?.id === undefined || ticketContext.id === null) {
      return undefined;
    }
    const parsed = Number(ticketContext.id);
    return Number.isSafeInteger(parsed) && parsed > 0 ? parsed : undefined;
  }, [routeTicketId, ticketContext?.id]);

  const activeTicketLabel = useMemo(() => {
    if (activeTicketId === undefined) return undefined;
    if (
      ticketContext &&
      String(ticketContext.id) === String(activeTicketId) &&
      ticketContext.name
    ) {
      const title = ticketContext.title?.trim();
      return title
        ? `${ticketContext.name} — ${title}`
        : `${ticketContext.name}`;
    }
    return `#${activeTicketId}`;
  }, [activeTicketId, ticketContext]);

  const [ticketInclusion, setTicketInclusion] = useState<{
    ticketId?: number;
    pathname?: string;
    include: boolean;
  }>({ include: true });
  if (
    ticketInclusion.ticketId !== undefined &&
    (activeTicketId === undefined ||
      ticketInclusion.ticketId !== activeTicketId ||
      ticketInclusion.pathname !== location.pathname)
  ) {
    setTicketInclusion({ include: true });
  }
  const includeTicket =
    activeTicketId !== undefined &&
    (ticketInclusion.ticketId !== activeTicketId ||
      ticketInclusion.pathname !== location.pathname ||
      ticketInclusion.include);

  const updateTicketContext = useCallback(
    (nextContext: OranguTicketContext | null) => {
      setTicketContext(nextContext);
      if (nextContext?.id !== undefined && nextContext.id !== null) {
        const nextId = Number(nextContext.id);
        if (Number.isSafeInteger(nextId) && nextId > 0) {
          setTicketInclusion((current) =>
            current.ticketId === undefined || current.ticketId === nextId
              ? current
              : { include: true },
          );
        }
      }
    },
    [],
  );

  const value = useMemo<OranguContextValue>(
    () => ({
      enabled,
      open,
      openAssistant: (useTicketContext) => {
        if (useTicketContext === true) {
          setTicketInclusion({
            ticketId: activeTicketId,
            pathname: location.pathname,
            include: true,
          });
        } else if (useTicketContext === false && activeTicketId !== undefined) {
          setTicketInclusion({
            ticketId: activeTicketId,
            pathname: location.pathname,
            include: false,
          });
        }
        setOpen(true);
      },
      closeAssistant: () => setOpen(false),
      toggleAssistant: () => setOpen((current) => !current),
      activeTicketId,
      activeTicketLabel,
      includeTicket,
      setIncludeTicket: (next) =>
        setTicketInclusion({
          ticketId: activeTicketId,
          pathname: location.pathname,
          include: next,
        }),
      setTicketContext: updateTicketContext,
    }),
    [
      enabled,
      open,
      activeTicketId,
      activeTicketLabel,
      location.pathname,
      includeTicket,
      updateTicketContext,
    ],
  );

  return (
    <OranguContext.Provider value={value}>{children}</OranguContext.Provider>
  );
}

export function useOranguTicketContext(
  ticketId?: Id,
  ticketName?: string,
  ticketTitle?: string,
) {
  const { setTicketContext } = useContext(OranguContext);

  useEffect(() => {
    if (ticketId === undefined || ticketId === null) {
      setTicketContext(null);
      return;
    }
    setTicketContext({
      id: ticketId,
      name: ticketName,
      title: ticketTitle,
    });
    return () => setTicketContext(null);
  }, [ticketId, ticketName, ticketTitle, setTicketContext]);
}

export function OranguAssistantTrigger({
  ticketPage = false,
}: {
  ticketPage?: boolean;
}) {
  const {
    enabled,
    open,
    openAssistant,
    toggleAssistant,
    activeTicketId,
    includeTicket,
  } = useContext(OranguContext);

  if (!enabled) return null;

  const hasTicketContext = activeTicketId !== undefined && includeTicket;

  return (
    <Button
      type="button"
      variant="outline"
      aria-expanded={open}
      onClick={() => {
        if (ticketPage) {
          openAssistant(true);
        } else {
          toggleAssistant();
        }
      }}
    >
      <TranslatedText
        text={
          ticketPage || hasTicketContext
            ? "Ask about this ticket"
            : "Ask orangu"
        }
      />
    </Button>
  );
}

export interface OranguWindowState {
  contextKey: string;
  history: Turn[];
  prompt: string;
  error: string;
  pending: boolean;
  requestEpoch: number;
}

export function oranguContextKey(
  activeTicketId?: number,
  includeTicket = true,
): string {
  return activeTicketId !== undefined
    ? `${activeTicketId}:${includeTicket ? "ticket" : "general"}`
    : "general";
}

export function createInitialOranguWindowState(
  contextKey: string,
): OranguWindowState {
  return {
    contextKey,
    history: [],
    prompt: "",
    error: "",
    pending: false,
    requestEpoch: 0,
  };
}

export function resetOranguWindowState(
  state: OranguWindowState,
  nextContextKey: string,
): OranguWindowState {
  return {
    contextKey: nextContextKey,
    history: [],
    prompt: "",
    error: "",
    pending: false,
    requestEpoch: state.requestEpoch + 1,
  };
}

export function beginOranguSubmit(
  state: OranguWindowState,
  contextKey: string,
): OranguWindowState {
  return {
    ...state,
    contextKey,
    error: "",
    pending: true,
  };
}

export function applyOranguReply(
  state: OranguWindowState,
  epoch: number,
  question: string,
  reply: string,
): OranguWindowState {
  if (state.requestEpoch !== epoch) {
    return state;
  }
  return {
    ...state,
    history: [
      ...state.history,
      { role: "user", content: question },
      { role: "assistant", content: reply },
    ],
    prompt: "",
    error: "",
    pending: false,
  };
}

export function applyOranguError(
  state: OranguWindowState,
  epoch: number,
  message: string,
): OranguWindowState {
  if (state.requestEpoch !== epoch) {
    return state;
  }
  return {
    ...state,
    error: message,
    pending: false,
  };
}

export function OranguAssistantWindow() {
  const { t } = useTranslation();
  const {
    enabled,
    open,
    closeAssistant,
    activeTicketId,
    activeTicketLabel,
    includeTicket,
    setIncludeTicket,
  } = useContext(OranguContext);
  const contextKey = oranguContextKey(activeTicketId, includeTicket);
  const [windowState, setWindowState] = useState<OranguWindowState>(() =>
    createInitialOranguWindowState(contextKey),
  );
  const prevContextKeyRef = useRef(contextKey);
  const epochRef = useRef(0);
  const abortRef = useRef<AbortController | null>(null);
  const submitting = useRef(false);
  const logRef = useRef<HTMLDivElement>(null);

  const activeState =
    windowState.contextKey === contextKey
      ? windowState
      : createInitialOranguWindowState(contextKey);
  const { history, prompt, error, pending } = activeState;

  useEffect(() => {
    if (prevContextKeyRef.current === contextKey) {
      return;
    }
    prevContextKeyRef.current = contextKey;
    abortRef.current?.abort();
    abortRef.current = null;
    submitting.current = false;
    const nextEpoch = epochRef.current + 1;
    epochRef.current = nextEpoch;
    setWindowState((current) => ({
      ...resetOranguWindowState(current, contextKey),
      requestEpoch: nextEpoch,
    }));
  }, [contextKey]);

  useEffect(() => {
    return () => {
      abortRef.current?.abort();
      abortRef.current = null;
    };
  }, []);

  useEffect(() => {
    if (logRef.current) {
      logRef.current.scrollTop = logRef.current.scrollHeight;
    }
  }, [history.length]);

  if (!enabled || !open) return null;

  const requestTicketId = includeTicket ? activeTicketId : undefined;
  const inputId =
    requestTicketId !== undefined
      ? `orangu-${requestTicketId}`
      : "orangu-question";

  function clearConversation() {
    abortRef.current?.abort();
    abortRef.current = null;
    submitting.current = false;
    epochRef.current += 1;
    const nextEpoch = epochRef.current;
    setWindowState((current) => ({
      ...resetOranguWindowState(current, contextKey),
      requestEpoch: nextEpoch,
    }));
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (submitting.current || !prompt.trim()) return;
    submitting.current = true;
    const epoch = epochRef.current;
    const controller = new AbortController();
    abortRef.current = controller;
    setWindowState((current) => beginOranguSubmit(current, contextKey));
    const question = prompt.trim();
    try {
      const recent = history.slice(-4);
      while (
        recent.reduce((size, turn) => size + turn.content.length, 0) > 24000
      ) {
        recent.splice(0, 2);
      }
      const response = await postJson<{ reply: string }>(
        "/api/orangu/chat",
        {
          prompt: question,
          ticketId: requestTicketId,
          history: recent,
        },
        { signal: controller.signal },
      );
      if (epochRef.current !== epoch) return;
      setWindowState((current) =>
        applyOranguReply(current, epoch, question, response.reply),
      );
    } catch (cause) {
      if (
        controller.signal.aborted ||
        (cause instanceof DOMException && cause.name === "AbortError") ||
        epochRef.current !== epoch
      ) {
        return;
      }
      const message =
        cause instanceof Error ? cause.message : t("Unable to contact orangu");
      setWindowState((current) => applyOranguError(current, epoch, message));
    } finally {
      if (abortRef.current === controller) {
        abortRef.current = null;
      }
      if (epochRef.current === epoch) {
        submitting.current = false;
      }
    }
  }

  return (
    <section
      role="dialog"
      aria-modal="false"
      aria-label={t(
        requestTicketId !== undefined ? "Ticket assistant" : "orangu assistant",
      )}
      onKeyDown={(event) => {
        if (event.key === "Escape" && !pending) {
          closeAssistant();
        }
      }}
      className="fixed bottom-4 right-4 z-40 w-[min(27rem,calc(100vw-2rem))] max-h-[min(44rem,calc(100dvh-5rem))] flex flex-col rounded-xl border bg-background text-foreground shadow-xl"
    >
      <div className="flex items-start justify-between gap-2 border-b bg-muted/30 px-4 py-3 rounded-t-xl">
        <div className="min-w-0 space-y-1">
          <h2 className="text-base font-semibold leading-none">
            <TranslatedText
              text={
                requestTicketId !== undefined
                  ? "Ticket assistant"
                  : "orangu assistant"
              }
            />
          </h2>
          {activeTicketLabel && (
            <p
              className="truncate text-xs font-medium text-muted-foreground"
              title={activeTicketLabel}
            >
              {activeTicketLabel}
            </p>
          )}
        </div>
        <Button
          type="button"
          variant="ghost"
          size="icon"
          className="h-7 w-7 shrink-0"
          aria-label={t("Close")}
          onClick={closeAssistant}
        >
          <XIcon className="h-4 w-4" />
        </Button>
      </div>

      <div className="space-y-2 border-b px-4 py-2.5">
        <p className="text-xs text-muted-foreground">
          <TranslatedText
            text={
              requestTicketId !== undefined
                ? "Your question and this ticket’s visible text will be sent to the configured orangu server. Review suggestions before using them. Replies are not saved to tickets."
                : "Your questions will be sent to the configured orangu server. Review suggestions before using them. Replies are not saved to tickets."
            }
          />
        </p>
        {activeTicketId !== undefined && (
          <label className="flex items-center gap-2 text-xs font-medium cursor-pointer select-none">
            <input
              type="checkbox"
              checked={includeTicket}
              onChange={(event) => {
                const nextInclude = event.target.checked;
                setIncludeTicket(nextInclude);
              }}
              className="h-3.5 w-3.5 accent-primary"
            />
            <TranslatedText text="Include ticket context" />
          </label>
        )}
      </div>

      <div
        ref={logRef}
        role="log"
        aria-label={t("Conversation")}
        className="flex-1 min-h-[6rem] space-y-3 overflow-y-auto px-4 py-3"
      >
        {history.map((turn, index) => (
          <div
            key={index}
            className={
              turn.role === "user"
                ? "rounded-lg bg-muted px-3 py-2 text-sm whitespace-pre-wrap break-words"
                : "rounded-lg border bg-card px-3 py-2 text-sm whitespace-pre-wrap break-words"
            }
          >
            <strong className="block mb-1 text-xs font-semibold">
              <TranslatedText text={turn.role === "user" ? "You" : "orangu"} />
            </strong>
            <p>{turn.content}</p>
          </div>
        ))}
      </div>

      <form onSubmit={submit} className="space-y-2.5 border-t px-4 py-3">
        <label htmlFor={inputId} className="sr-only">
          <TranslatedText text="Question" />
        </label>
        <Textarea
          id={inputId}
          rows={2}
          value={prompt}
          maxLength={4000}
          disabled={pending}
          onChange={(event) => {
            const nextPrompt = event.target.value;
            setWindowState((current) => ({
              ...(current.contextKey === contextKey
                ? current
                : {
                    ...createInitialOranguWindowState(contextKey),
                    requestEpoch: epochRef.current,
                  }),
              prompt: nextPrompt,
            }));
          }}
          placeholder={
            requestTicketId !== undefined
              ? t("Summarize this ticket or suggest a reply…")
              : t("How can I help?")
          }
        />
        {error && (
          <p role="alert" className="text-xs text-destructive">
            {error}
          </p>
        )}
        <div className="flex gap-2">
          <Button type="submit" size="sm" disabled={pending || !prompt.trim()}>
            <TranslatedText text={pending ? "Thinking…" : "Send"} />
          </Button>
          <Button
            type="button"
            size="sm"
            variant="outline"
            disabled={pending}
            onClick={clearConversation}
          >
            <TranslatedText text="New chat" />
          </Button>
        </div>
        <p role="status" className="text-xs text-muted-foreground">
          <TranslatedText
            text={
              pending
                ? "Waiting for orangu…"
                : "Only the latest two exchanges are included in follow-up questions. Chats stay in this page’s memory."
            }
          />
        </p>
      </form>
    </section>
  );
}

export default OranguAssistantTrigger;
