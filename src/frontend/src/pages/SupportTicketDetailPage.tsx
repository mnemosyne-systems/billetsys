/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import type { ChangeEvent, FormEvent } from "react";
import { useEffect, useRef, useState } from "react";
import { useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "sonner";
import { TicketReference } from "../components/tickets/OptionalTicketReferences";
import {
  OranguAssistantTrigger,
  useOranguTicketContext,
} from "../components/common/OranguAssistant";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import MarkdownContent from "../components/markdown/MarkdownContent";
import LexicalEditor from "../components/editor/LexicalEditor";
import MessageVisibilityField from "../components/tickets/MessageVisibilityField";
import CustomFieldsFields from "../components/tickets/CustomFieldsFields";
import {
  InactiveIcon,
  isInactive,
  UserHoverLink,
  UserReferenceInlineList,
} from "../components/users/UserComponents";
import { ExternalUserPicker } from "../components/users/ExternalUserPicker";
import useJson from "../hooks/useJson";
import useAttachmentFile, {
  attachmentDataPath,
  downloadFile,
  downloadOnClick,
} from "../hooks/useAttachmentFile";
import useSubmissionGuard from "../hooks/useSubmissionGuard";
import useNumberShortcuts from "../hooks/useNumberShortcuts";
import { postForm, postMultipart } from "../utils/api";
import type { FormEntries } from "../utils/api";
import {
  customFieldValues,
  hasActiveCustomFields,
  serializeCustomFields,
} from "../utils/customFields";
import {
  formatFileSize,
  toQueryString,
  versionLabel,
} from "../utils/formatting";
import { resolvePostRedirectPath } from "../utils/routing";
import { safeExternalUrl } from "../utils/navigation";
import type { SessionPageProps } from "../types/app";
import type {
  AttachmentDetail,
  AttachmentReference,
  CrossReferenceEntry,
  CrossReferencesResponse,
  MessageReference,
  NamedEntity,
  SupportTicketDetailRecord,
  VersionInfo,
  ArticleReferenceEntry,
  EventEntry,
} from "../types/domain";
import type { SupportTicketDetailState } from "../types/forms";
import { Button } from "../components/ui/button";
import { Field, FieldLabel } from "../components/ui/field";
import { Input } from "../components/ui/input";
import { Textarea } from "../components/ui/textarea";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "../components/ui/table";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";
import { Ratings } from "../components/ui/ratings";
import { Card, CardContent } from "../components/ui/card";
import { Spinner } from "../components/ui/spinner";
import { Alert, AlertDescription, AlertTitle } from "../components/ui/alert";
import { CalendarOffIcon } from "lucide-react";
import AsciinemaPlayer from "../components/common/AsciinemaPlayer";

interface SupportTicketDetailPageProps extends SessionPageProps {
  apiBase?: string;
  backPath?: string;
  titleFallback?: string;
  secondaryUsersLabel?: string;
  enableAttachmentPreviews?: boolean;
}

function resolvedMimeType(file: { type?: string; name?: string }): string {
  const ext = (file.name || "").toLowerCase();
  if (ext.endsWith(".cast")) return "application/x-asciinema";
  return file.type || "application/octet-stream";
}

function attachmentPreviewKind(
  attachment: AttachmentReference,
): "image" | "text" | "markdown" | "pdf" | "asciinema" | null {
  const mimeType = (attachment.mimeType || "").toLowerCase();
  const name = (attachment.name || "").toLowerCase();

  if (mimeType.startsWith("image/")) {
    return "image";
  }
  if (mimeType === "application/pdf" || name.endsWith(".pdf")) {
    return "pdf";
  }
  if (
    mimeType === "text/markdown" ||
    mimeType === "text/x-markdown" ||
    name.endsWith(".md") ||
    name.endsWith(".markdown") ||
    name.endsWith(".mdown") ||
    name.endsWith(".mkdn")
  ) {
    return "markdown";
  }
  if (mimeType === "application/x-asciinema" || name.endsWith(".cast")) {
    return "asciinema";
  }
  if (
    mimeType === "text/plain" ||
    mimeType.startsWith("text/plain;") ||
    name.endsWith(".txt") ||
    name.endsWith(".log")
  ) {
    return "text";
  }
  return null;
}

function attachmentPreviewText(detail: AttachmentDetail | null): string {
  if (!detail) {
    return "";
  }
  return (
    (detail.lines || []).map((line) => line.content).join("\n") ||
    detail.messageBody ||
    ""
  );
}

function AttachmentSummary({
  attachment,
}: {
  attachment: AttachmentReference;
}) {
  const dataPath = attachmentDataPath(attachment);
  return (
    <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between sm:gap-4">
      <span className="min-w-0 text-sm font-semibold text-[var(--color-header-bg)]">
        <a
          className="break-all hover:underline"
          href={dataPath}
          onClick={downloadOnClick(dataPath, attachment.name)}
        >
          {attachment.name}
        </a>
      </span>
      <span className="shrink-0 text-xs text-muted-foreground">
        {attachment.mimeType || "application/octet-stream"} -{" "}
        {attachment.sizeLabel}
      </span>
    </div>
  );
}

function AttachmentPreview({
  attachment,
}: {
  attachment: AttachmentReference;
}) {
  const [previewRequested, setPreviewRequested] = useState(false);
  const previewKind = attachmentPreviewKind(attachment);
  const previewState = useJson<AttachmentDetail>(
    previewRequested && previewKind && attachment.id
      ? `/api/attachments/${attachment.id}`
      : null,
  );
  const preview = previewState.data;
  const file = useAttachmentFile(
    preview &&
      (previewKind === "image" ||
        previewKind === "pdf" ||
        previewKind === "asciinema")
      ? attachmentDataPath(attachment)
      : null,
    previewKind === "pdf" ? "application/pdf" : undefined,
  );

  if (!previewKind) {
    return <AttachmentSummary attachment={attachment} />;
  }

  return (
    <div
      className="group relative"
      onMouseEnter={() => setPreviewRequested(true)}
      onFocusCapture={() => setPreviewRequested(true)}
    >
      <AttachmentSummary attachment={attachment} />

      <div className="pointer-events-auto absolute left-10 top-full z-30 hidden w-80 max-w-[calc(100vw-4rem)] pt-2 group-hover:block group-focus-within:block md:w-96">
        {previewState.loading || file.loading ? (
          <div className="rounded-md border bg-background p-4 text-sm text-muted-foreground shadow-lg">
            <TranslatedText text="Loading preview..." />
          </div>
        ) : previewState.error ||
          previewState.unauthorized ||
          previewState.forbidden ||
          file.error ||
          !preview ? (
          <div className="rounded-md border bg-background p-4 text-sm text-muted-foreground shadow-lg">
            <TranslatedText text="Preview unavailable." />
          </div>
        ) : previewKind === "image" && file.url ? (
          <div className="overflow-hidden rounded-md border bg-background shadow-lg">
            <img
              src={file.url}
              alt={attachment.name}
              className="max-h-80 w-full object-contain"
            />
          </div>
        ) : previewKind === "pdf" && file.url ? (
          <embed
            type="application/pdf"
            className="h-96 w-full rounded-md border bg-background shadow-lg"
            src={file.url}
            title={`Preview of ${attachment.name || "attachment"}`}
          />
        ) : previewKind === "markdown" ? (
          <div className="max-h-96 overflow-auto rounded-md border bg-background p-4 shadow-lg">
            <MarkdownContent>{attachmentPreviewText(preview)}</MarkdownContent>
          </div>
        ) : previewKind === "asciinema" && file.url ? (
          <div className="overflow-hidden rounded-md border bg-background shadow-lg">
            <AsciinemaPlayer src={file.url} />
          </div>
        ) : (
          <pre className="max-h-96 overflow-auto rounded-md border bg-background p-4 text-xs shadow-lg">
            {attachmentPreviewText(preview)}
          </pre>
        )}
      </div>
    </div>
  );
}

function TicketMessageCard({
  message,
  enableAttachmentPreviews,
  crossReferences,
  articleReferences,
}: {
  message: MessageReference;
  enableAttachmentPreviews: boolean;
  crossReferences?: CrossReferenceEntry[];
  articleReferences?: ArticleReferenceEntry[];
}) {
  const { t } = useTranslation();
  const author = message.author;
  const authorLabel =
    author?.displayName || author?.username || author?.name || t("Unknown");

  return (
    <article className="overflow-visible rounded-md border border-border/80 bg-card shadow-sm">
      <div className="flex items-center justify-between gap-4 bg-[var(--color-buttons-bg)] px-4 py-3 text-sm font-semibold text-[var(--color-buttons-text)]">
        <span>{message.dateLabel || "-"}</span>
        <div className="flex items-center justify-end gap-1 whitespace-nowrap text-right">
          {message.isPublic === false && (
            <span>
              {" "}
              <TranslatedText text="(Private)" />{" "}
            </span>
          )}
          <span>
            {author?.detailPath ? (
              <UserHoverLink
                user={author}
                className="!text-[var(--color-buttons-text)] hover:!text-[var(--color-buttons-text)] hover:underline"
              >
                {authorLabel}
              </UserHoverLink>
            ) : (
              authorLabel
            )}
          </span>
        </div>
      </div>

      <div className="space-y-4 px-4 py-4">
        <div className="prose prose-sm max-w-none text-foreground dark:prose-invert [&>p:first-child]:mt-0 [&>p:last-child]:mb-0">
          <MarkdownContent
            crossReferences={crossReferences}
            articleReferences={articleReferences}
          >
            {message.body || ""}
          </MarkdownContent>
        </div>
      </div>

      {(message.attachments || []).length > 0 && (
        <div className="border-t border-border/70 bg-[var(--color-surface-accent)]/60">
          {(message.attachments || []).map(
            (attachment: AttachmentReference) => (
              <div
                key={attachment.id}
                className="border-b border-border/50 px-4 py-3 last:border-b-0"
              >
                {enableAttachmentPreviews ? (
                  <AttachmentPreview attachment={attachment} />
                ) : (
                  <AttachmentSummary attachment={attachment} />
                )}
              </div>
            ),
          )}
        </div>
      )}
    </article>
  );
}

function ActivityTimeline({ events }: { events: EventEntry[] }) {
  if (!events || events.length === 0) {
    return (
      <div className="space-y-4 pt-4">
        <h2 className="px-1 text-3xl font-bold tracking-tight">
          <TranslatedText text="Activity Timeline" />
        </h2>
        <div className="relative border-l-2 border-border/60 ml-4 pl-6 space-y-8 py-2">
          <TranslatedText text="No events yet" />
        </div>
      </div>
    );
  }
  return (
    <div className="space-y-4 pt-4">
      <h2 className="px-1 text-3xl font-bold tracking-tight">
        <TranslatedText text="Activity Timeline" />
      </h2>
      <div className="relative border-l-2 border-border/60 ml-4 pl-6 space-y-8 py-2">
        {events.map((event) => {
          const authorLabel =
            event.user?.displayName ||
            event.user?.username ||
            event.user?.fullName ||
            "System";
          return (
            <div key={event.id} className="relative">
              <div className="absolute -left-[33px] top-1 flex h-6 w-6 items-center justify-center rounded-full border-2 border-muted-foreground/30 bg-background text-muted-foreground">
                <svg
                  xmlns="http://www.w3.org/2000/svg"
                  width="12"
                  height="12"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth="2"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                >
                  <circle cx="12" cy="12" r="10" />
                  <polyline points="12 6 12 12 16 14" />
                </svg>
              </div>
              <div className="text-sm text-muted-foreground mb-1">
                {event.dateLabel || "-"}
              </div>
              <div className="text-sm rounded-md border border-border/40 bg-card/50 p-3 shadow-sm inline-block">
                <span className="font-semibold text-foreground">
                  <span
                    className={
                      event.user && isInactive(event.user)
                        ? "line-through decoration-2 text-muted-foreground"
                        : undefined
                    }
                  >
                    {authorLabel}
                  </span>
                  {event.user && isInactive(event.user) && <InactiveIcon />}
                </span>{" "}
                <span className="text-muted-foreground">
                  <TranslatedText text="triggered action:" />
                </span>{" "}
                <span className="font-medium text-foreground lowercase">
                  {event.action ? event.action.replaceAll("_", " ") : "unknown"}
                </span>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

export default function SupportTicketDetailPage({
  sessionState,
  apiBase = "/api/support/tickets",
  titleFallback = "Support ticket",
  secondaryUsersLabel = "TAM",
  enableAttachmentPreviews = false,
}: SupportTicketDetailPageProps) {
  const { t } = useTranslation();
  const { id } = useParams();
  const location = useLocation();
  const navigate = useNavigate();

  const [refreshNonce, setRefreshNonce] = useState(0);
  const ticketState = useJson<SupportTicketDetailRecord>(
    id ? `${apiBase}/${id}${toQueryString({ refresh: refreshNonce })}` : null,
    { keepPreviousData: true, resetKey: id },
  );
  const ticket = ticketState.data;
  useOranguTicketContext(ticket?.id, ticket?.name, ticket?.title);
  const refsState = useJson<CrossReferencesResponse>(
    id
      ? `${apiBase}/${id}/references${toQueryString({ refresh: refreshNonce })}`
      : null,
    { keepPreviousData: true, resetKey: id },
  );
  const [formState, setFormState] = useState<SupportTicketDetailState | null>(
    null,
  );
  const [saveState, setSaveState] = useState({ saving: false, error: "" });
  const submissionGuard = useSubmissionGuard();
  const [replyState, setReplyState] = useState({ saving: false, error: "" });
  const [replyBody, setReplyBody] = useState("");
  const [replyEditorKey, setReplyEditorKey] = useState(0);
  const [replyIsPublic, setReplyIsPublic] = useState(true);
  const [files, setFiles] = useState<File[]>([]);
  const [ratingValue, setRatingValue] = useState<number>(0);
  const [ratingComment, setRatingComment] = useState("");
  const [ratingState, setRatingState] = useState({ saving: false, error: "" });
  const replyInputRef = useRef<HTMLTextAreaElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const messagesHeadingRef = useRef<HTMLHeadingElement | null>(null);
  const [scrollToMessages, setScrollToMessages] = useState(false);
  const [messageSortDir, setMessageSortDir] = useState<"asc" | "desc">("desc");
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState("");
  const appliedSessionDefault = useRef(false);

  useEffect(() => {
    if (!appliedSessionDefault.current && sessionState.data) {
      appliedSessionDefault.current = true;
      if (sessionState.data.defaultMessageSortDirection === "asc") {
        setMessageSortDir("asc");
      }
    }
  }, [sessionState.data]);
  const isClosed = ticket?.displayStatus === "Closed";
  const canEditStatus = ticket?.editableStatus ?? true;
  const canEditCategory = ticket?.editableCategory ?? true;
  const canEditExternalIssue = ticket?.editableExternalIssue ?? true;
  const canEditAffectsVersion = ticket?.editableAffectsVersion ?? true;
  const canEditResolvedVersion = ticket?.editableResolvedVersion ?? true;
  const showLevelField =
    apiBase !== "/api/user/tickets" || sessionState.data?.role === "tam";
  const showExternalContributors =
    sessionState.data?.role === "support" || sessionState.data?.role === "tam";
  const showUserUsers =
    sessionState.data?.role === "user" ||
    sessionState.data?.role === "superuser";
  const canEditCustomFields = ticket?.editableCustomFields === true;
  const hasEditableCustomFields = hasActiveCustomFields(ticket?.customFields);

  useNumberShortcuts({ enableFieldJumps: true });

  const downloadExport = async () => {
    if (!ticket?.exportPath || exporting) {
      return;
    }
    setExporting(true);
    setExportError("");
    try {
      const url = `${ticket.exportPath}${ticket.exportPath.includes("?") ? "&" : "?"}dir=${messageSortDir}`;
      await downloadFile(url, `${ticket.name || "ticket"}.pdf`);
    } catch {
      setExportError(t("Export failed. Please try again."));
      toast.error(t("Export failed. Please try again."));
    } finally {
      setExporting(false);
    }
  };

  const ticketHeading = ticket?.name || ticket?.title || titleFallback;
  const showSummaryField =
    Boolean(ticket?.title || formState?.title) &&
    (ticket?.title || formState?.title) !== ticket?.name;
  const crossReferences = [
    ...(refsState.data?.references ?? []),
    ...(refsState.data?.referencedBy ?? []),
  ];
  const relatedTickets = Array.from(
    new Map(
      crossReferences.map((reference) => [reference.ticketId, reference]),
    ).values(),
  ).sort((left, right) => left.ticketName.localeCompare(right.ticketName));
  const relatedArticles = Array.from(
    new Map(
      (refsState.data?.articles ?? []).map((reference) => [
        reference.articleId,
        reference,
      ]),
    ).values(),
  ).sort((left, right) =>
    (left.articleTitle ?? "").localeCompare(right.articleTitle ?? ""),
  );

  const [showEvent, setShowEvents] = useState<boolean>(false);

  useEffect(() => {
    if (!ticket) {
      return;
    }
    setFormState({
      title: ticket.title || "",
      status: ticket.displayStatus || "Open",
      categoryId: ticket.categoryId ? String(ticket.categoryId) : "none",
      externalIssueLink: ticket.externalIssueLink || "",
      affectsVersionId: ticket.affectsVersionId
        ? String(ticket.affectsVersionId)
        : "none",
      resolvedVersionId: ticket.resolvedVersionId
        ? String(ticket.resolvedVersionId)
        : "none",
      customFields: customFieldValues(ticket.customFields),
    });
    setRatingValue(ticket.rating ?? 0);
    setRatingComment(ticket.ratingComment ?? "");
  }, [ticket]);

  useEffect(() => {
    if (ticketState.error && ticket) {
      toast.error(ticketState.error);
    }
  }, [ticketState.error, ticket]);

  useEffect(() => {
    if (!ticket || ticketState.loading) {
      return;
    }
    const params = new URLSearchParams(location.search);
    const shouldScrollFromQuery =
      params.has("replyAdded") || params.has("grouped");
    if (!scrollToMessages && !shouldScrollFromQuery) {
      return;
    }
    messagesHeadingRef.current?.scrollIntoView({
      behavior: "smooth",
      block: "start",
    });
    setScrollToMessages(false);
    if (shouldScrollFromQuery) {
      window.history.replaceState(
        {},
        "",
        ticket.actionPath || location.pathname,
      );
    }
  }, [
    ticket,
    ticketState.loading,
    scrollToMessages,
    location.search,
    location.pathname,
  ]);

  const updateFormState = <K extends keyof SupportTicketDetailState>(
    field: K,
    value: SupportTicketDetailState[K],
  ) => {
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
  };

  const saveTicket = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!ticket || !formState || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const entries: FormEntries = [
        ["title", formState.title],
        ["status", formState.status],
        ["companyId", ticket.companyId],
        ["companyEntitlementId", ticket.companyEntitlementId],
        [
          "categoryId",
          formState.categoryId && formState.categoryId !== "none"
            ? formState.categoryId
            : null,
        ],
        ["externalIssueLink", formState.externalIssueLink],
        [
          "affectsVersionId",
          formState.affectsVersionId === "none"
            ? ""
            : formState.affectsVersionId,
        ],
        [
          "resolvedVersionId",
          formState.resolvedVersionId && formState.resolvedVersionId !== "none"
            ? formState.resolvedVersionId
            : null,
        ],
      ];
      if (canEditCustomFields && hasEditableCustomFields) {
        entries.push([
          "customFields",
          serializeCustomFields(ticket.customFields, formState.customFields),
        ]);
      }
      const response = await postForm(
        ticket.actionPath || `${apiBase}/${id || ""}`,
        entries,
        {
          headers: { "X-Billetsys-Client": "react" },
        },
      );
      const redirectPath = await resolvePostRedirectPath(
        response,
        ticket.actionPath || `${apiBase}/${id || ""}`,
      );
      if (redirectPath !== location.pathname) {
        toast.success(t("Ticket updated successfully."));
        navigate(redirectPath);
      } else {
        setRefreshNonce((current) => current + 1);
        toast.success(t("Ticket updated successfully."));
      }
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error ? error.message : t("Unable to save ticket."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to save ticket."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  const submitRating = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!ticket || !submissionGuard.tryEnter()) {
      return;
    }

    try {
      setRatingState({ saving: true, error: "" });
      const response = await postForm(
        `/tickets/${ticket.id}/rating`,
        [
          ["rating", String(ratingValue)],
          ["ratingComment", ratingComment],
        ],
        { headers: { "X-Billetsys-Client": "react" } },
      );

      const redirectPath = await resolvePostRedirectPath(
        response,
        location.pathname,
      );

      if (redirectPath !== location.pathname) {
        toast.success(t("Rating submitted successfully."));
        navigate(redirectPath);
      } else {
        setRefreshNonce((current) => current + 1);
        toast.success(t("Rating submitted successfully."));
      }
    } catch (error: unknown) {
      setRatingState({
        saving: false,
        error:
          error instanceof Error
            ? error.message
            : t("Unable to submit rating."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to submit rating."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setRatingState({ saving: false, error: "" });
  };

  const addReplyFiles = (event: ChangeEvent<HTMLInputElement>) => {
    const nextFiles = Array.from(event.target.files || []);
    if (nextFiles.length === 0) {
      return;
    }
    setFiles((current) => [...current, ...nextFiles]);
    event.target.value = "";
  };

  const removeReplyFile = (index: number) => {
    setFiles((current) =>
      current.filter((_, fileIndex) => fileIndex !== index),
    );
  };

  const submitReply = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!ticket || !ticket.messageActionPath || !submissionGuard.tryEnter()) {
      return;
    }

    try {
      setReplyState({ saving: true, error: "" });

      const response = await postMultipart(
        ticket.messageActionPath,
        [
          ["body", replyBody],
          ["isPublic", replyIsPublic],
          ...files.map((file): [string, File] => ["attachments", file]),
        ],
        {
          headers: { "X-Billetsys-Client": "react" },
        },
      );

      const redirectPath = await resolvePostRedirectPath(
        response,
        location.pathname,
      );

      if (redirectPath !== location.pathname) {
        toast.success(t("Reply added successfully."));
        navigate(redirectPath);
      } else {
        setRefreshNonce((current) => current + 1);
        setReplyBody("");
        setReplyEditorKey((current) => current + 1);
        setReplyIsPublic(true);
        setFiles([]);
        if (fileInputRef.current) {
          fileInputRef.current.value = "";
        }
        setScrollToMessages(true);
        toast.success(t("Reply added successfully."));
      }
    } catch (error: unknown) {
      setReplyState({
        saving: false,
        error:
          error instanceof Error ? error.message : t("Unable to add reply."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to add reply."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }

    setReplyState({ saving: false, error: "" });
  };

  return (
    <section className="w-full px-4 md:px-8 xl:px-12 mx-auto mt-4 mb-16">
      <DataState state={ticketState} emptyMessage={t("Ticket not found.")}>
        {ticket && formState && (
          <div className="space-y-8">
            <PageHeader
              title={ticketHeading}
              actions={<OranguAssistantTrigger ticketPage />}
              subtitle={
                showSummaryField ? ticket.title || formState.title : undefined
              }
            />
            {(ticket.availabilityWarnings ?? []).length > 0 && (
              <Alert variant="destructive">
                <CalendarOffIcon />
                <AlertTitle>
                  <TranslatedText text="Out of office" />
                </AlertTitle>
                <AlertDescription>
                  <ul className="list-disc pl-4">
                    {(ticket.availabilityWarnings ?? []).map((warning) => (
                      <li key={warning}>{warning}</li>
                    ))}
                  </ul>
                </AlertDescription>
              </Alert>
            )}
            <TicketReference ticketId={ticket.id} />
            <form onSubmit={saveTicket} className="space-y-8">
              <div className="grid gap-5 md:grid-cols-2">
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Title" />
                  </FieldLabel>
                  <Input value={ticket.name || ticketHeading} readOnly />
                </Field>
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Company" />
                  </FieldLabel>
                  {ticket.companyId ? (
                    <div className="flex h-10 items-center rounded-md border bg-muted/50 px-3">
                      <a
                        className="text-sm font-medium text-primary hover:underline"
                        href={`/support/companies/${ticket.companyId}`}
                      >
                        {ticket.companyName || "-"}
                      </a>
                    </div>
                  ) : (
                    <Input value={ticket.companyName || "-"} readOnly />
                  )}
                </Field>
                {showSummaryField && (
                  <Field className="md:col-span-2">
                    <FieldLabel>
                      <TranslatedText text="Summary" />
                    </FieldLabel>
                    {isClosed ? (
                      <Input
                        value={formState.title || ticket.title || ""}
                        readOnly
                        data-shortcut-index="1"
                      />
                    ) : (
                      <Input
                        value={formState.title}
                        onChange={(event) =>
                          updateFormState("title", event.target.value)
                        }
                        data-shortcut-index="1"
                        required
                      />
                    )}
                  </Field>
                )}
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Category" />
                  </FieldLabel>
                  {isClosed || !canEditCategory ? (
                    <Input
                      value={ticket.categoryName || "-"}
                      readOnly
                      data-shortcut-index="2"
                    />
                  ) : (
                    <Select
                      value={formState.categoryId}
                      onValueChange={(value) =>
                        updateFormState("categoryId", value)
                      }
                    >
                      <SelectTrigger data-shortcut-index="2">
                        <SelectValue placeholder={t("Select a category")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(ticket.categories || []).map(
                          (category: NamedEntity) => (
                            <SelectItem
                              key={category.id}
                              value={String(category.id)}
                            >
                              {category.name}
                            </SelectItem>
                          ),
                        )}
                      </SelectContent>
                    </Select>
                  )}
                </Field>
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Entitlement" />
                  </FieldLabel>
                  <Input
                    value={ticket.entitlementName || "-"}
                    readOnly
                    className={
                      ticket.ticketEntitlementExpired
                        ? "text-destructive border-destructive"
                        : ""
                    }
                  />
                </Field>
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Status" />
                  </FieldLabel>
                  {isClosed || !canEditStatus ? (
                    <Input
                      value={t(formState.status || "-")}
                      readOnly
                      data-shortcut-index="3"
                    />
                  ) : (
                    <Select
                      value={formState.status}
                      onValueChange={(value) =>
                        updateFormState("status", value)
                      }
                    >
                      <SelectTrigger data-shortcut-index="3">
                        <SelectValue placeholder={t("Select status")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(ticket.statusOptions || []).map((option) => (
                          <SelectItem key={option} value={option}>
                            {t(option)}
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  )}
                </Field>
                {showLevelField && (
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Level" />
                    </FieldLabel>
                    <Input
                      value={ticket.levelName || "-"}
                      readOnly
                      className={
                        ticket.ticketEntitlementExpired
                          ? "text-destructive border-destructive"
                          : ""
                      }
                    />
                  </Field>
                )}
                <Field>
                  <FieldLabel>
                    <TranslatedText text="External issue" />
                  </FieldLabel>
                  {isClosed || !canEditExternalIssue ? (
                    formState.externalIssueLink ? (
                      <div className="h-10 px-3 py-2 border rounded-md bg-muted/50 truncate">
                        {safeExternalUrl(formState.externalIssueLink) ? (
                          <a
                            href={safeExternalUrl(formState.externalIssueLink)}
                            target="_blank"
                            rel="noreferrer"
                            className="text-sm font-medium text-primary hover:underline truncate"
                            data-shortcut-index="4"
                          >
                            {formState.externalIssueLink}
                          </a>
                        ) : (
                          <span
                            className="text-sm font-medium truncate"
                            data-shortcut-index="4"
                          >
                            {formState.externalIssueLink}
                          </span>
                        )}
                      </div>
                    ) : (
                      <Input value="-" readOnly data-shortcut-index="4" />
                    )
                  ) : (
                    <div className="relative flex items-center">
                      <Input
                        value={formState.externalIssueLink}
                        onChange={(event) =>
                          updateFormState(
                            "externalIssueLink",
                            event.target.value,
                          )
                        }
                        data-shortcut-index="4"
                        className="pr-14"
                      />
                      {safeExternalUrl(formState.externalIssueLink) ? (
                        <a
                          className="absolute right-3 top-1/2 -translate-y-1/2 text-sm font-medium text-primary hover:underline bg-background pl-2"
                          href={safeExternalUrl(formState.externalIssueLink)}
                          target="_blank"
                          rel="noreferrer"
                        >
                          <TranslatedText text="Open" />
                        </a>
                      ) : null}
                    </div>
                  )}
                </Field>
                {showLevelField ? (
                  <div className="hidden md:block" aria-hidden="true" />
                ) : null}
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Affects" />
                  </FieldLabel>
                  {isClosed || !canEditAffectsVersion ? (
                    <Input
                      value={
                        versionLabel(
                          ticket.versions,
                          formState.affectsVersionId,
                        ) || "-"
                      }
                      readOnly
                      data-shortcut-index="5"
                    />
                  ) : (
                    <Select
                      value={formState.affectsVersionId}
                      onValueChange={(value) =>
                        updateFormState("affectsVersionId", value)
                      }
                    >
                      <SelectTrigger data-shortcut-index="5">
                        <SelectValue placeholder={t("Version")} />
                      </SelectTrigger>
                      <SelectContent position="popper">
                        <SelectItem value="none">-</SelectItem>
                        {(ticket.versions || []).map((version: VersionInfo) => (
                          <SelectItem
                            key={version.id}
                            value={String(version.id)}
                          >
                            {version.name} ({version.date})
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  )}
                </Field>
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Resolved" />
                  </FieldLabel>
                  {isClosed || !canEditResolvedVersion ? (
                    <Input
                      value={
                        versionLabel(
                          ticket.versions,
                          formState.resolvedVersionId,
                        ) || "-"
                      }
                      readOnly
                      data-shortcut-index="6"
                    />
                  ) : (
                    <Select
                      value={formState.resolvedVersionId}
                      onValueChange={(value) =>
                        updateFormState("resolvedVersionId", value)
                      }
                    >
                      <SelectTrigger data-shortcut-index="6">
                        <SelectValue placeholder={t("Version")} />
                      </SelectTrigger>
                      <SelectContent position="popper">
                        <SelectItem value="none">-</SelectItem>
                        {(ticket.versions || []).map((version: VersionInfo) => (
                          <SelectItem
                            key={version.id}
                            value={String(version.id)}
                          >
                            {version.name} ({version.date})
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  )}
                </Field>
                {(() => {
                  return (
                    <>
                      {relatedTickets.length > 0 ? (
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Related" />
                          </FieldLabel>
                          <div className="border rounded-md overflow-hidden">
                            <Table>
                              <TableBody>
                                {relatedTickets.map((ref) => (
                                  <TableRow key={ref.ticketId}>
                                    <TableCell className="text-sm border-r">
                                      <a
                                        href={ref.detailPath}
                                        className="text-primary underline"
                                        target="_blank"
                                        rel="noreferrer"
                                      >
                                        #{ref.ticketName}
                                      </a>
                                    </TableCell>
                                    <TableCell className="text-sm text-muted-foreground truncate max-w-0 w-full">
                                      {ref.ticketTitle}
                                    </TableCell>
                                  </TableRow>
                                ))}
                              </TableBody>
                            </Table>
                          </div>
                        </Field>
                      ) : (
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Related" />
                          </FieldLabel>
                          <div className="text-sm text-muted-foreground">-</div>
                        </Field>
                      )}
                      {relatedArticles.length > 0 ? (
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Articles" />
                          </FieldLabel>
                          <div className="border rounded-md overflow-hidden">
                            <Table>
                              <TableBody>
                                {relatedArticles.map((ref) => (
                                  <TableRow key={ref.articleId}>
                                    <TableCell className="text-sm">
                                      <a
                                        href={ref.detailPath}
                                        className="text-primary underline"
                                        target="_blank"
                                        rel="noreferrer"
                                      >
                                        {ref.articleTitle}
                                      </a>
                                    </TableCell>
                                  </TableRow>
                                ))}
                              </TableBody>
                            </Table>
                          </div>
                        </Field>
                      ) : (
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Articles" />
                          </FieldLabel>
                          <div className="text-sm text-muted-foreground">-</div>
                        </Field>
                      )}
                    </>
                  );
                })()}
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Support" />
                  </FieldLabel>
                  <UserReferenceInlineList users={ticket.supportUsers} />
                </Field>
                <Field>
                  <FieldLabel>
                    {ticket.secondaryUsersLabel || secondaryUsersLabel}
                  </FieldLabel>
                  <UserReferenceInlineList
                    users={ticket.secondaryUsers || ticket.tamUsers}
                  />
                </Field>
                {showExternalContributors && (
                  <Field className="md:col-span-2">
                    <FieldLabel>
                      <TranslatedText text="External Contributors" />
                    </FieldLabel>
                    <ExternalUserPicker
                      ticketId={ticket.id}
                      role={sessionState.data?.role || ""}
                      users={ticket.externalUsers || []}
                      isClosed={isClosed}
                      onUpdate={() => setRefreshNonce((current) => current + 1)}
                    />
                  </Field>
                )}
                {showUserUsers && (
                  <Field className="md:col-span-2">
                    <FieldLabel>
                      <TranslatedText text="Participants" />
                    </FieldLabel>
                    <ExternalUserPicker
                      ticketId={ticket.id}
                      role={sessionState.data?.role || ""}
                      users={ticket.userUsers || []}
                      isClosed={isClosed}
                      onUpdate={() => setRefreshNonce((current) => current + 1)}
                      endpointSuffix="participants"
                    />
                  </Field>
                )}
                <CustomFieldsFields
                  fields={ticket.customFields}
                  values={formState.customFields}
                  onChange={(fieldId, value) =>
                    setFormState((current) =>
                      current
                        ? {
                            ...current,
                            customFields: {
                              ...current.customFields,
                              [fieldId]: value,
                            },
                          }
                        : current,
                    )
                  }
                  editable={canEditCustomFields}
                  enforceRequired={false}
                />
              </div>

              {saveState.error && (
                <p className="text-sm font-medium text-destructive">
                  {saveState.error}
                </p>
              )}

              {!isClosed &&
                (canEditStatus ||
                  canEditCategory ||
                  canEditExternalIssue ||
                  canEditAffectsVersion ||
                  canEditResolvedVersion ||
                  (canEditCustomFields && hasEditableCustomFields)) && (
                  <div className="flex justify-end pt-6">
                    <Button type="submit" disabled={saveState.saving}>
                      {saveState.saving ? t("Saving...") : t("Save")}
                    </Button>
                  </div>
                )}
            </form>

            {(ticket.displayStatus === "Resolved" || ticket.rating != null) && (
              <div className="space-y-4">
                <h2 className="px-1 text-3xl font-bold tracking-tight">
                  <TranslatedText text="Rating" />
                </h2>
                {ticket.rating != null && ticket.rating >= 1 ? (
                  <Card>
                    <CardContent className="space-y-2">
                      <Ratings
                        value={ticket.rating}
                        variant="yellow"
                        size={24}
                      />
                      {ticket.ratingComment && (
                        <p className="text-sm text-muted-foreground">
                          {ticket.ratingComment}
                        </p>
                      )}
                    </CardContent>
                  </Card>
                ) : ticket.rating === -1 ? (
                  <Card>
                    <CardContent>
                      <p className="text-sm text-muted-foreground">
                        <TranslatedText text="This ticket was automatically closed without a rating." />
                      </p>
                    </CardContent>
                  </Card>
                ) : sessionState.data?.role === "user" ||
                  sessionState.data?.role === "superuser" ? (
                  <Card>
                    <CardContent>
                      <form onSubmit={submitRating}>
                        <div className="grid grid-cols-1 md:grid-cols-[2fr_3fr] gap-x-8 gap-y-4 items-start">
                          <div className="space-y-3">
                            <label
                              id="rating-label"
                              className="text-base font-semibold"
                            >
                              <TranslatedText text="How would you rate the resolution of this ticket?" />
                            </label>
                            <Ratings
                              value={ratingValue}
                              onValueChange={setRatingValue}
                              asInput
                              variant="yellow"
                              size={24}
                              aria-labelledby="rating-label"
                            />
                            {ratingState.error && (
                              <p className="text-sm font-medium text-destructive">
                                {ratingState.error}
                              </p>
                            )}
                          </div>
                          <div className="space-y-2">
                            <label
                              htmlFor="rating-comment"
                              className="text-base font-semibold"
                            >
                              <TranslatedText text="Optional comment" />
                            </label>
                            <Textarea
                              id="rating-comment"
                              value={ratingComment}
                              onChange={(e) => setRatingComment(e.target.value)}
                              placeholder={t(
                                "Tell us about your experience...",
                              )}
                              maxLength={2000}
                              rows={3}
                            />
                            <div className="flex justify-end">
                              <Button
                                type="submit"
                                disabled={
                                  ratingState.saving || ratingValue === 0
                                }
                              >
                                {ratingState.saving
                                  ? t("Submitting...")
                                  : t("Submit")}
                              </Button>
                            </div>
                          </div>
                        </div>
                      </form>
                    </CardContent>
                  </Card>
                ) : (
                  <Card>
                    <CardContent>
                      <p className="text-muted-foreground">
                        <TranslatedText text="This ticket is resolved but has not been rated yet." />
                      </p>
                    </CardContent>
                  </Card>
                )}
              </div>
            )}

            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 px-1">
                <h2
                  className="text-3xl font-bold tracking-tight rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
                  ref={messagesHeadingRef}
                  tabIndex={-1}
                  data-shortcut-index="7"
                >
                  <TranslatedText text="Messages" />
                </h2>
                {ticket.messages && ticket.messages.length > 1 ? (
                  <Select
                    value={messageSortDir}
                    onValueChange={(value) => {
                      appliedSessionDefault.current = true;
                      setMessageSortDir(value as "asc" | "desc");
                    }}
                  >
                    <SelectTrigger
                      className="w-[160px]"
                      aria-label={t("Message order")}
                    >
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="desc">
                        <TranslatedText text="Newest first" />
                      </SelectItem>
                      <SelectItem value="asc">
                        <TranslatedText text="Oldest first" />
                      </SelectItem>
                    </SelectContent>
                  </Select>
                ) : null}
              </div>
              {!ticket.messages || ticket.messages.length === 0 ? (
                <p className="rounded-md border border-border/80 bg-muted/20 p-4 text-muted-foreground">
                  <TranslatedText text="No messages yet." />
                </p>
              ) : (
                <div className="space-y-4">
                  {[...(ticket.messages || [])]
                    .sort((a, b) => {
                      const aTime = a.date ? new Date(a.date).getTime() : 0;
                      const bTime = b.date ? new Date(b.date).getTime() : 0;
                      return messageSortDir === "asc"
                        ? aTime - bTime
                        : bTime - aTime;
                    })

                    .map((message) => (
                      <TicketMessageCard
                        key={`msg-${message.id}`}
                        message={message}
                        enableAttachmentPreviews={enableAttachmentPreviews}
                        crossReferences={crossReferences}
                        articleReferences={relatedArticles}
                      />
                    ))}
                </div>
              )}
            </div>

            <Button type="submit" onClick={() => setShowEvents(!showEvent)}>
              <TranslatedText text="Events" />
            </Button>
            {showEvent && <ActivityTimeline events={ticket.events || []} />}

            {!isClosed ? (
              <div className="space-y-4">
                <div className="flex items-center justify-between gap-4 px-1">
                  <h2 className="text-3xl font-bold tracking-tight">
                    <TranslatedText text="Reply" />
                  </h2>
                  <MessageVisibilityField
                    role={sessionState.data?.role}
                    checked={replyIsPublic}
                    onCheckedChange={setReplyIsPublic}
                    inline
                  />
                </div>
                <form className="space-y-6" onSubmit={submitReply}>
                  <LexicalEditor
                    key={replyEditorKey}
                    value={replyBody}
                    onChange={setReplyBody}
                    inputRef={replyInputRef}
                    name="body"
                    rows={6}
                    required
                    ticketSuggestApiBase={apiBase}
                    excludeTicketId={ticket.id}
                    data-shortcut-index="8"
                  />

                  <div className="space-y-3">
                    <label className="text-sm font-semibold leading-none peer-disabled:cursor-not-allowed peer-disabled:opacity-70">
                      <TranslatedText text="Attachments" />
                    </label>
                    <div className="overflow-hidden rounded-md border">
                      <Table>
                        <TableHeader>
                          <TableRow className="bg-muted/50 hover:bg-muted/50">
                            <TableHead>
                              <TranslatedText text="Name" />
                            </TableHead>
                            <TableHead>
                              <TranslatedText text="Type" />
                            </TableHead>
                            <TableHead>
                              <TranslatedText text="Size" />
                            </TableHead>
                            <TableHead className="w-[100px]"></TableHead>
                          </TableRow>
                        </TableHeader>
                        <TableBody>
                          {files.map((file, index) => (
                            <TableRow
                              key={`${file.name}-${file.size}-${index}`}
                            >
                              <TableCell className="font-medium">
                                {file.name}
                              </TableCell>
                              <TableCell className="text-muted-foreground">
                                {resolvedMimeType(file)}
                              </TableCell>
                              <TableCell className="text-muted-foreground">
                                {formatFileSize(file.size)}
                              </TableCell>
                              <TableCell className="text-right">
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="sm"
                                  className="h-8 px-2 text-destructive hover:bg-destructive/10 hover:text-destructive"
                                  onClick={() => removeReplyFile(index)}
                                >
                                  <TranslatedText text="Remove" />
                                </Button>
                              </TableCell>
                            </TableRow>
                          ))}
                          {files.length === 0 && (
                            <TableRow>
                              <TableCell
                                colSpan={4}
                                className="h-24 text-center text-muted-foreground"
                              >
                                <TranslatedText text="No attachments selected." />
                              </TableCell>
                            </TableRow>
                          )}
                        </TableBody>
                      </Table>
                    </div>
                    <div className="pt-2">
                      <Input
                        ref={fileInputRef}
                        type="file"
                        name="attachments"
                        multiple
                        className="max-w-xs cursor-pointer"
                        onChange={addReplyFiles}
                      />
                    </div>
                  </div>

                  {replyState.error && (
                    <p className="text-sm font-medium text-destructive">
                      {replyState.error}
                    </p>
                  )}

                  <div className="mt-8 flex items-center justify-between pt-6">
                    <div>
                      {ticket.exportPath && (
                        <Button
                          variant="outline"
                          type="button"
                          onClick={downloadExport}
                          disabled={exporting}
                        >
                          {exporting ? t("Exporting…") : t("Export")}
                        </Button>
                      )}
                    </div>
                    <Button type="submit" disabled={replyState.saving}>
                      {replyState.saving ? (
                        <>
                          <Spinner className="size-4" />
                          {t("Adding...")}
                        </>
                      ) : (
                        t("Add")
                      )}
                    </Button>
                  </div>
                </form>
              </div>
            ) : (
              ticket.exportPath && (
                <div className="flex justify-end pt-4 mt-2">
                  <Button
                    variant="outline"
                    type="button"
                    onClick={downloadExport}
                    disabled={exporting}
                  >
                    {exporting ? t("Exporting…") : t("Export History")}
                  </Button>
                </div>
              )
            )}
            {exportError && (
              <p className="text-sm font-medium text-destructive text-right pt-2">
                {exportError}
              </p>
            )}
          </div>
        )}
      </DataState>
    </section>
  );
}
