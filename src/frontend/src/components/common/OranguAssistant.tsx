/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useRef, useState, type FormEvent } from "react";
import type { Id } from "../../types/app";
import useJson from "../../hooks/useJson";
import { postJson } from "../../utils/api";
import { Button } from "../ui/button";
import { Textarea } from "../ui/textarea";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "../ui/dialog";

interface Turn {
  role: "user" | "assistant";
  content: string;
}

export default function OranguAssistant({ ticketId }: { ticketId?: Id }) {
  const status = useJson<{ enabled: boolean }>("/api/orangu");
  const [history, setHistory] = useState<Turn[]>([]);
  const [prompt, setPrompt] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const submitting = useRef(false);

  if (!status.data?.enabled) return null;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (submitting.current || !prompt.trim()) return;
    submitting.current = true;
    setPending(true);
    setError("");
    const question = prompt.trim();
    try {
      const recent = history.slice(-4);
      while (
        recent.reduce((size, turn) => size + turn.content.length, 0) > 24000
      ) {
        recent.splice(0, 2);
      }
      const response = await postJson<{ reply: string }>("/api/orangu/chat", {
        prompt: question,
        ticketId,
        history: recent,
      });
      setHistory([
        ...history,
        { role: "user", content: question },
        { role: "assistant", content: response.reply },
      ]);
      setPrompt("");
    } catch (cause) {
      setError(
        cause instanceof Error ? cause.message : "Unable to contact Orangu.",
      );
    } finally {
      submitting.current = false;
      setPending(false);
    }
  }

  return (
    <Dialog>
      <DialogTrigger asChild>
        <Button type="button" variant="outline">
          {ticketId ? "Ask about this ticket" : "Ask Orangu"}
        </Button>
      </DialogTrigger>
      <DialogContent className="sm:max-w-2xl max-h-[90dvh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>
            {ticketId ? "Ticket assistant" : "Orangu assistant"}
          </DialogTitle>
          <DialogDescription>
            {ticketId
              ? "Your question and this ticket’s visible text will be sent to the configured Orangu server. "
              : "Your questions will be sent to the configured Orangu server. "}
            Review suggestions before using them. Replies are not saved to
            tickets.
          </DialogDescription>
        </DialogHeader>
        <div
          role="log"
          aria-label="Conversation"
          className="space-y-4 max-h-[45dvh] overflow-y-auto"
        >
          {history.map((turn, index) => (
            <div
              key={index}
              className="whitespace-pre-wrap break-words text-sm"
            >
              <strong>{turn.role === "user" ? "You" : "Orangu"}</strong>
              <p>{turn.content}</p>
            </div>
          ))}
        </div>
        <form onSubmit={submit} className="space-y-3">
          <label htmlFor={ticketId ? `orangu-${ticketId}` : "orangu-question"}>
            Question
          </label>
          <Textarea
            id={ticketId ? `orangu-${ticketId}` : "orangu-question"}
            value={prompt}
            maxLength={4000}
            disabled={pending}
            onChange={(event) => setPrompt(event.target.value)}
            placeholder={
              ticketId
                ? "Summarize this ticket or suggest a reply…"
                : "How can I help?"
            }
          />
          {error && (
            <p role="alert" className="text-destructive">
              {error}
            </p>
          )}
          <div className="flex gap-2">
            <Button type="submit" disabled={pending || !prompt.trim()}>
              {pending ? "Thinking…" : "Send"}
            </Button>
            <Button
              type="button"
              variant="outline"
              disabled={pending}
              onClick={() => {
                setHistory([]);
                setError("");
                setPrompt("");
              }}
            >
              New chat
            </Button>
          </div>
          <p role="status" className="text-xs text-muted-foreground">
            {pending
              ? "Waiting for Orangu…"
              : "Only the latest two exchanges are included in follow-up questions. Chats stay in this page’s memory."}
          </p>
        </form>
      </DialogContent>
    </Dialog>
  );
}
