/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import type { FormEvent } from "react";
import { useEffect, useState } from "react";
import { useLocation, useNavigate, useParams } from "react-router-dom";
import { toast } from "sonner";
import { TicketReference } from "../components/tickets/OptionalTicketReferences";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import CustomFieldsFields from "../components/tickets/CustomFieldsFields";
import useJson from "../hooks/useJson";
import useSubmissionGuard from "../hooks/useSubmissionGuard";
import useNumberShortcuts from "../hooks/useNumberShortcuts";
import { postForm } from "../utils/api";
import {
  customFieldValues,
  hasActiveCustomFields,
  serializeCustomFields,
} from "../utils/customFields";
import { toQueryString } from "../utils/formatting";
import { resolvePostRedirectPath } from "../utils/routing";
import type { SessionPageProps } from "../types/app";
import type {
  CompanyEntitlementOption,
  NamedEntity,
  TicketWorkbenchBootstrap,
  VersionInfo,
} from "../types/domain";
import type { TicketWorkbenchFormState } from "../types/forms";
import { SUPPORT_TICKET_STATUSES } from "../types/tickets";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "../components/ui/card";
import { Button } from "../components/ui/button";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "../components/ui/alert-dialog";
import { Field, FieldLabel } from "../components/ui/field";
import { Input } from "../components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";
import { Ratings } from "../components/ui/ratings";

export default function TicketWorkbenchFormPage(props: SessionPageProps) {
  const { t } = useTranslation();
  void props;
  const navigate = useNavigate();

  const { id } = useParams();
  const location = useLocation();
  const query = new URLSearchParams(location.search);
  const requestedCompanyId = query.get("companyId") || "";
  const [formState, setFormState] = useState<TicketWorkbenchFormState | null>(
    null,
  );
  const [saveState, setSaveState] = useState({ saving: false, error: "" });
  const submissionGuard = useSubmissionGuard();
  const bootstrapState = useJson<TicketWorkbenchBootstrap>(
    `/api/ticket-workbench/bootstrap${toQueryString({ ticketId: id, companyId: formState?.companyId || requestedCompanyId })}`,
  );
  const bootstrap = bootstrapState.data;

  useNumberShortcuts({ enableFieldJumps: true });

  useEffect(() => {
    if (!bootstrap) {
      return;
    }
    setFormState((current) => {
      if (
        !current ||
        String(current.id || "") !== String(bootstrap.ticket?.id || "")
      ) {
        return {
          id: bootstrap.ticket?.id ? String(bootstrap.ticket.id) : "",
          title: bootstrap.ticket?.title || "",
          status: bootstrap.ticket?.status || "Open",
          companyId: bootstrap.ticket?.companyId
            ? String(bootstrap.ticket.companyId)
            : "",
          companyEntitlementId: bootstrap.ticket?.companyEntitlementId
            ? String(bootstrap.ticket.companyEntitlementId)
            : "",
          categoryId: bootstrap.ticket?.categoryId
            ? String(bootstrap.ticket.categoryId)
            : "",
          externalIssueLink: bootstrap.ticket?.externalIssueLink || "",
          affectsVersionId: bootstrap.ticket?.affectsVersionId
            ? String(bootstrap.ticket.affectsVersionId)
            : "",
          resolvedVersionId: bootstrap.ticket?.resolvedVersionId
            ? String(bootstrap.ticket.resolvedVersionId)
            : "",
          customFields: customFieldValues(bootstrap.customFields),
        };
      }
      const entitlements = bootstrap.entitlements || [];
      const versions = bootstrap.versions || [];
      return {
        ...current,
        companyEntitlementId: entitlements.some(
          (option) => String(option.id) === current.companyEntitlementId,
        )
          ? current.companyEntitlementId
          : entitlements[0]?.id
            ? String(entitlements[0].id)
            : "",
        affectsVersionId: versions.some(
          (option) => String(option.id) === current.affectsVersionId,
        )
          ? current.affectsVersionId
          : versions[0]?.id
            ? String(versions[0].id)
            : "",
        resolvedVersionId: versions.some(
          (option) => String(option.id) === current.resolvedVersionId,
        )
          ? current.resolvedVersionId
          : "",
        customFields: Object.fromEntries(
          (bootstrap.customFields || []).map((field) => [
            String(field.id),
            current.customFields[String(field.id)] ?? "",
          ]),
        ),
      };
    });
  }, [bootstrap]);

  const updateFormState = <K extends keyof TicketWorkbenchFormState>(
    field: K,
    value: TicketWorkbenchFormState[K],
  ) => {
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
  };

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!formState || !bootstrap || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const entries: Array<[string, string]> = [
        ["title", formState.title],
        ["status", formState.status],
        ["companyId", formState.companyId],
        ["companyEntitlementId", formState.companyEntitlementId],
        ["categoryId", formState.categoryId],
        ["externalIssueLink", formState.externalIssueLink],
        ["affectsVersionId", formState.affectsVersionId],
        ["resolvedVersionId", formState.resolvedVersionId],
      ];
      if (hasActiveCustomFields(bootstrap.customFields)) {
        entries.push([
          "customFields",
          serializeCustomFields(bootstrap.customFields, formState.customFields),
        ]);
      }
      const response = await postForm(bootstrap.submitPath, entries);
      toast.success(
        bootstrap.edit
          ? "Ticket updated successfully."
          : "Ticket created successfully.",
      );
      navigate(await resolvePostRedirectPath(response, "/tickets"));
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

  const deleteTicket = async () => {
    if (!id || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const response = await postForm(`/tickets/${id}/delete`, []);
      toast.success(t("Ticket deleted."));
      navigate(await resolvePostRedirectPath(response, "/tickets"));
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error
            ? error.message
            : t("Unable to delete ticket."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to delete ticket."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  return (
    <section className="w-full mt-4">
      <PageHeader
        title={t(bootstrap?.title || "Ticket form")}
        actions={
          id ? (
            <AlertDialog>
              <AlertDialogTrigger asChild>
                <Button
                  type="button"
                  variant="destructive"
                  disabled={saveState.saving}
                >
                  <TranslatedText text="Delete ticket" />
                </Button>
              </AlertDialogTrigger>
              <AlertDialogContent>
                <AlertDialogHeader>
                  <AlertDialogTitle>
                    <TranslatedText text="Are you sure?" />
                  </AlertDialogTitle>
                  <AlertDialogDescription>
                    <TranslatedText text="This action cannot be undone. This will permanently delete this ticket." />{" "}
                  </AlertDialogDescription>
                </AlertDialogHeader>
                <AlertDialogFooter>
                  <AlertDialogCancel>
                    <TranslatedText text="Cancel" />
                  </AlertDialogCancel>
                  <AlertDialogAction
                    onClick={deleteTicket}
                    className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
                  >
                    <TranslatedText text="Delete" />
                  </AlertDialogAction>
                </AlertDialogFooter>
              </AlertDialogContent>
            </AlertDialog>
          ) : null
        }
      />

      <DataState
        state={bootstrapState}
        emptyMessage={t("Unable to load the ticket form.")}
      >
        {bootstrap && formState && (
          <form className="space-y-6 pb-20" onSubmit={submit}>
            {bootstrap.ticket?.id != null && (
              <TicketReference ticketId={bootstrap.ticket.id} />
            )}
            <Card>
              <CardContent className="grid gap-6">
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Title" />{" "}
                    <span className="text-destructive">*</span>
                  </FieldLabel>
                  <Input
                    value={formState.title}
                    onChange={(event) =>
                      updateFormState("title", event.target.value)
                    }
                    required
                    data-shortcut-index="1"
                  />
                </Field>

                <div className="grid gap-6 md:grid-cols-2">
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Status" />
                    </FieldLabel>
                    <Select
                      value={formState.status || undefined}
                      onValueChange={(value) =>
                        updateFormState("status", value)
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="2">
                        <SelectValue placeholder={t("Select status")} />
                      </SelectTrigger>
                      <SelectContent>
                        {SUPPORT_TICKET_STATUSES.filter(
                          (status) => status !== "Resolved",
                        ).map((status) => (
                          <SelectItem key={status} value={status}>
                            {status}
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Company" />
                    </FieldLabel>
                    <Select
                      value={formState.companyId || undefined}
                      onValueChange={(value) =>
                        setFormState((current) =>
                          current
                            ? {
                                ...current,
                                companyId: value,
                                companyEntitlementId: "",
                                affectsVersionId: "",
                                resolvedVersionId: "",
                              }
                            : current,
                        )
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="3">
                        <SelectValue placeholder={t("Select company")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(bootstrap.companies || []).map(
                          (company: NamedEntity) => (
                            <SelectItem
                              key={company.id}
                              value={String(company.id)}
                            >
                              {company.name}
                            </SelectItem>
                          ),
                        )}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Entitlement" />
                    </FieldLabel>
                    <Select
                      value={formState.companyEntitlementId || undefined}
                      onValueChange={(value) =>
                        updateFormState("companyEntitlementId", value)
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="4">
                        <SelectValue placeholder={t("Select entitlement")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(bootstrap.entitlements || []).map(
                          (entitlement: CompanyEntitlementOption) => (
                            <SelectItem
                              key={entitlement.id}
                              value={String(entitlement.id)}
                            >
                              {entitlement.name}
                            </SelectItem>
                          ),
                        )}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Category" />
                    </FieldLabel>
                    <Select
                      value={formState.categoryId || undefined}
                      onValueChange={(value) =>
                        updateFormState("categoryId", value)
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="5">
                        <SelectValue placeholder={t("Select category")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(bootstrap.categories || []).map(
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
                  </Field>
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Affects version" />
                    </FieldLabel>
                    <Select
                      value={formState.affectsVersionId || undefined}
                      onValueChange={(value) =>
                        updateFormState("affectsVersionId", value)
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="6">
                        <SelectValue placeholder={t("Select version")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(bootstrap.versions || []).map(
                          (version: VersionInfo) => (
                            <SelectItem
                              key={version.id}
                              value={String(version.id)}
                            >
                              {version.name}
                            </SelectItem>
                          ),
                        )}
                      </SelectContent>
                    </Select>
                  </Field>
                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Resolved version" />
                    </FieldLabel>
                    <Select
                      value={formState.resolvedVersionId || undefined}
                      onValueChange={(value) =>
                        updateFormState("resolvedVersionId", value)
                      }
                    >
                      <SelectTrigger className="w-full" data-shortcut-index="7">
                        <SelectValue placeholder={t("Select version")} />
                      </SelectTrigger>
                      <SelectContent>
                        {(bootstrap.versions || []).map(
                          (version: VersionInfo) => (
                            <SelectItem
                              key={version.id}
                              value={String(version.id)}
                            >
                              {version.name}
                            </SelectItem>
                          ),
                        )}
                      </SelectContent>
                    </Select>
                  </Field>
                </div>

                <Field>
                  <FieldLabel>
                    <TranslatedText text="External issue" />
                  </FieldLabel>
                  <Input
                    value={formState.externalIssueLink}
                    onChange={(event) =>
                      updateFormState("externalIssueLink", event.target.value)
                    }
                    placeholder="https://github.com/..."
                    data-shortcut-index="8"
                  />
                </Field>

                {(bootstrap.customFields || []).length > 0 && (
                  <div className="grid gap-6 md:grid-cols-2">
                    <CustomFieldsFields
                      fields={bootstrap.customFields}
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
                      editable={formState.status !== "Closed"}
                      enforceRequired={!bootstrap.edit}
                    />
                  </div>
                )}
              </CardContent>
            </Card>

            {bootstrap.edit && bootstrap.ticket?.rating != null && (
              <Card>
                <CardHeader>
                  <CardTitle>
                    <TranslatedText text="Rating" />
                  </CardTitle>
                </CardHeader>
                <CardContent className="space-y-4">
                  <Ratings value={bootstrap.ticket.rating} variant="yellow" />
                  {bootstrap.ticket.ratingComment && (
                    <p className="text-sm text-muted-foreground mt-2">
                      {bootstrap.ticket.ratingComment}
                    </p>
                  )}
                </CardContent>
              </Card>
            )}

            {bootstrap.edit && (
              <Card>
                <CardHeader>
                  <CardTitle>
                    <TranslatedText text="Messages" />
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  <ul className="space-y-3">
                    {(bootstrap.messages || []).map((message) => (
                      <li key={message.id} className="text-sm">
                        <strong className="font-medium text-foreground">
                          {message.dateLabel || "-"}
                        </strong>{" "}
                        {message.isPublic === false && (
                          <span className="font-medium text-muted-foreground">
                            <TranslatedText text="(Private)" />{" "}
                          </span>
                        )}{" "}
                        <span className="text-muted-foreground">
                          - {message.body || t("No message body")}
                        </span>
                      </li>
                    ))}
                    {(!bootstrap.messages ||
                      bootstrap.messages.length === 0) && (
                      <li className="text-sm text-muted-foreground italic">
                        <TranslatedText text="No messages yet." />
                      </li>
                    )}
                  </ul>
                </CardContent>
              </Card>
            )}

            {saveState.error && (
              <p className="text-sm font-medium text-destructive">
                {saveState.error}
              </p>
            )}

            <div className="flex items-center justify-end space-x-3 pt-4">
              <Button type="submit" disabled={saveState.saving}>
                {saveState.saving
                  ? t("Saving...")
                  : bootstrap.edit
                    ? t("Save")
                    : t("Create")}
              </Button>
            </div>
          </form>
        )}
      </DataState>
    </section>
  );
}
