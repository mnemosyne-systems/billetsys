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
import { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import AttachmentPicker from "../components/common/AttachmentPicker";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import MessageVisibilityField from "../components/tickets/MessageVisibilityField";
import CustomFieldsFields from "../components/tickets/CustomFieldsFields";
import { toast } from "sonner";
import LexicalEditor from "../components/editor/LexicalEditor";
import useJson from "../hooks/useJson";
import useSubmissionGuard from "../hooks/useSubmissionGuard";
import useNumberShortcuts from "../hooks/useNumberShortcuts";
import { postMultipart } from "../utils/api";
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
  SupportTicketCreateBootstrap,
  VersionInfo,
} from "../types/domain";
import type { SupportTicketCreateFormState } from "../types/forms";
import type { FormEntries } from "../utils/api";
import { Card, CardContent } from "../components/ui/card";
import { Button } from "../components/ui/button";
import { Field, FieldLabel } from "../components/ui/field";
import { Input } from "../components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";

interface SupportTicketCreatePageProps extends SessionPageProps {
  apiBase?: string;
  ticketSuggestApiBase?: string;
  backPath?: string;
  submitFallbackPath?: string;
  title?: string;
  description?: string;
  navigateTo?: string;
  compactCreateActions?: boolean;
  hideEntitlementLevel?: boolean;
}

export default function SupportTicketCreatePage({
  sessionState,
  apiBase = "/api/support/tickets/bootstrap",
  ticketSuggestApiBase = "/api/support/tickets",
  submitFallbackPath = "/support/tickets",
  title = "",
  description = "",
  navigateTo = "/support/tickets",
  compactCreateActions = false,
  hideEntitlementLevel = false,
}: SupportTicketCreatePageProps) {
  const { t } = useTranslation();
  const navigate = useNavigate();

  const [selectedCompanyId, setSelectedCompanyId] = useState("");
  const [selectedCompanyEntitlementId, setSelectedCompanyEntitlementId] =
    useState("");
  const bootstrapState = useJson<SupportTicketCreateBootstrap>(
    `${apiBase}${toQueryString({
      companyId: selectedCompanyId || undefined,
      companyEntitlementId: selectedCompanyEntitlementId || undefined,
    })}`,
  );
  const bootstrap = bootstrapState.data;
  const [formState, setFormState] =
    useState<SupportTicketCreateFormState | null>(null);
  const [files, setFiles] = useState<File[]>([]);
  const [saveState, setSaveState] = useState({ saving: false, error: "" });
  const messageInputRef = useRef<HTMLTextAreaElement | null>(null);
  const submissionGuard = useSubmissionGuard();
  const showFixedCompany = sessionState.data?.role === "superuser";
  useNumberShortcuts({ enableFieldJumps: true });
  useEffect(() => {
    if (!bootstrap) {
      return;
    }
    setFormState((current) => {
      const initialCompanyId = bootstrap.selectedCompanyId
        ? String(bootstrap.selectedCompanyId)
        : "";
      const initialEntitlementId = bootstrap.selectedCompanyEntitlementId
        ? String(bootstrap.selectedCompanyEntitlementId)
        : "";
      const initialAffectsVersionId = bootstrap.defaultAffectsVersion?.id
        ? String(bootstrap.defaultAffectsVersion.id)
        : "";
      if (!current) {
        setSelectedCompanyId(initialCompanyId);
        setSelectedCompanyEntitlementId(initialEntitlementId);
        return {
          ticketName: bootstrap.ticketName || "",
          title: bootstrap.title || "",
          companyId: initialCompanyId,
          companyEntitlementId: initialEntitlementId,
          categoryId: bootstrap.defaultCategoryId
            ? String(bootstrap.defaultCategoryId)
            : "",
          affectsVersionId: initialAffectsVersionId,
          message: "",
          isPublic: true,
          customFields: customFieldValues(bootstrap.customFields),
        };
      }
      const validEntitlementIds = (bootstrap.companyEntitlements || []).map(
        (entry) => String(entry.id),
      );
      const validVersionIds = (bootstrap.versions || []).map((version) =>
        String(version.id),
      );
      const nextEntitlementId = validEntitlementIds.includes(
        current.companyEntitlementId,
      )
        ? current.companyEntitlementId
        : initialEntitlementId;
      setSelectedCompanyEntitlementId(nextEntitlementId);
      return {
        ...current,
        ticketName: bootstrap.ticketName || current.ticketName,
        title: current.title,
        companyId: initialCompanyId || current.companyId,
        companyEntitlementId: nextEntitlementId,
        categoryId:
          current.categoryId ||
          (bootstrap.defaultCategoryId
            ? String(bootstrap.defaultCategoryId)
            : ""),
        affectsVersionId: validVersionIds.includes(current.affectsVersionId)
          ? current.affectsVersionId
          : initialAffectsVersionId,
        isPublic: current.isPublic,
        customFields: Object.fromEntries(
          (bootstrap.customFields || []).map((field) => [
            String(field.id),
            current.customFields[String(field.id)] ?? "",
          ]),
        ),
      };
    });
  }, [bootstrap]);

  const updateFormState = <K extends keyof SupportTicketCreateFormState>(
    field: K,
    value: SupportTicketCreateFormState[K],
  ) => {
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
  };

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!formState || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const entries: FormEntries = [
        ["status", "Open"],
        ["title", formState.title],
        ["message", formState.message],
        ["isPublic", formState.isPublic],
        ["companyId", formState.companyId],
        ["companyEntitlementId", formState.companyEntitlementId],
        ["categoryId", formState.categoryId || null],
        ["affectsVersionId", formState.affectsVersionId || null],
        ...files.map((file): [string, File] => ["attachments", file]),
      ];
      if (hasActiveCustomFields(bootstrap?.customFields)) {
        entries.push([
          "customFields",
          serializeCustomFields(
            bootstrap?.customFields,
            formState.customFields,
          ),
        ]);
      }
      const response = await postMultipart(
        bootstrap?.submitPath || submitFallbackPath,
        entries,
        {
          headers: { "X-Billetsys-Client": "react" },
        },
      );
      const redirectPath = await resolvePostRedirectPath(response, navigateTo);
      toast.success(
        redirectPath.includes("grouped=1")
          ? "Matching stack trace found — updated existing ticket."
          : "Support ticket created successfully.",
      );
      navigate(redirectPath);
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error
            ? error.message
            : t("Unable to create ticket."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to create ticket."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  return (
    <section className="w-full mt-4">
      {bootstrap?.ticketName || title || description ? (
        <PageHeader
          title={bootstrap?.ticketName || title}
          subtitle={description || undefined}
        />
      ) : null}

      <DataState
        state={bootstrapState}
        emptyMessage={t(
          "A company is required before creating a support ticket.",
        )}
      >
        {formState && bootstrap && (
          <form className="space-y-6 pb-20" onSubmit={submit}>
            <div className={compactCreateActions ? "grid gap-6" : undefined}>
              {!compactCreateActions ? (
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
                          <TranslatedText text="Company" />{" "}
                          <span className="text-destructive">*</span>
                        </FieldLabel>
                        {showFixedCompany ? (
                          <Input
                            value={
                              (bootstrap.companies || []).find(
                                (company: NamedEntity) =>
                                  String(company.id) === formState.companyId,
                              )?.name || ""
                            }
                            readOnly
                          />
                        ) : (
                          <Select
                            value={formState.companyId || undefined}
                            onValueChange={(value) => {
                              const nextCompanyId = value;
                              setSelectedCompanyId(nextCompanyId);
                              setSelectedCompanyEntitlementId("");
                              setFormState((current) =>
                                current
                                  ? {
                                      ...current,
                                      companyId: nextCompanyId,
                                      companyEntitlementId: "",
                                      affectsVersionId: "",
                                    }
                                  : current,
                              );
                            }}
                            required
                          >
                            <SelectTrigger className="w-full">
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
                        )}
                      </Field>
                      <Field>
                        <FieldLabel>
                          <TranslatedText text="Entitlement" />{" "}
                          <span className="text-destructive">*</span>
                        </FieldLabel>
                        <Select
                          value={formState.companyEntitlementId || undefined}
                          onValueChange={(value) => {
                            const nextEntitlementId = value;
                            setSelectedCompanyEntitlementId(nextEntitlementId);
                            setFormState((current) =>
                              current
                                ? {
                                    ...current,
                                    companyEntitlementId: nextEntitlementId,
                                    affectsVersionId: "",
                                  }
                                : current,
                            );
                          }}
                          required
                        >
                          <SelectTrigger
                            className="w-full"
                            data-shortcut-index="3"
                          >
                            <SelectValue
                              placeholder={t("Select entitlement")}
                            />
                          </SelectTrigger>
                          <SelectContent>
                            {(bootstrap.companyEntitlements || []).map(
                              (entry: CompanyEntitlementOption) => (
                                <SelectItem
                                  key={entry.id}
                                  value={String(entry.id)}
                                >
                                  {entry.name}
                                  {!hideEntitlementLevel && entry.levelName
                                    ? ` • ${entry.levelName}`
                                    : ""}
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
                          <SelectTrigger
                            className="w-full"
                            data-shortcut-index="4"
                          >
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
                          <TranslatedText text="Affects Version" />
                        </FieldLabel>
                        <Select
                          value={formState.affectsVersionId || undefined}
                          onValueChange={(value) =>
                            updateFormState("affectsVersionId", value)
                          }
                        >
                          <SelectTrigger
                            className="w-full"
                            data-shortcut-index="5"
                          >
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
                                  {version.date ? ` (${version.date})` : ""}
                                </SelectItem>
                              ),
                            )}
                          </SelectContent>
                        </Select>
                      </Field>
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
                        editable
                      />
                    </div>

                    <Field>
                      <FieldLabel>
                        <TranslatedText text="Message" />{" "}
                        <span className="text-destructive">*</span>
                      </FieldLabel>
                      <LexicalEditor
                        value={formState.message}
                        onChange={(value) => updateFormState("message", value)}
                        inputRef={messageInputRef}
                        rows={10}
                        required
                        ticketSuggestApiBase={ticketSuggestApiBase}
                        data-shortcut-index="6"
                      />
                    </Field>
                    <MessageVisibilityField
                      role={sessionState.data?.role}
                      checked={formState.isPublic}
                      onCheckedChange={(checked) =>
                        updateFormState("isPublic", checked)
                      }
                    />
                  </CardContent>
                </Card>
              ) : (
                <>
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
                    />
                  </Field>
                  <div className="grid gap-6 md:grid-cols-2">
                    <Field>
                      <FieldLabel>
                        <TranslatedText text="Company" />{" "}
                        <span className="text-destructive">*</span>
                      </FieldLabel>
                      {showFixedCompany ? (
                        <Input
                          value={
                            (bootstrap.companies || []).find(
                              (company: NamedEntity) =>
                                String(company.id) === formState.companyId,
                            )?.name || ""
                          }
                          readOnly
                        />
                      ) : (
                        <Select
                          value={formState.companyId || undefined}
                          onValueChange={(value) => {
                            const nextCompanyId = value;
                            setSelectedCompanyId(nextCompanyId);
                            setSelectedCompanyEntitlementId("");
                            setFormState((current) =>
                              current
                                ? {
                                    ...current,
                                    companyId: nextCompanyId,
                                    companyEntitlementId: "",
                                    affectsVersionId: "",
                                  }
                                : current,
                            );
                          }}
                          required
                        >
                          <SelectTrigger
                            className="w-full"
                            data-shortcut-index="2"
                          >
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
                      )}
                    </Field>
                    <Field>
                      <FieldLabel>
                        <TranslatedText text="Entitlement" />{" "}
                        <span className="text-destructive">*</span>
                      </FieldLabel>
                      <Select
                        value={formState.companyEntitlementId || undefined}
                        onValueChange={(value) => {
                          const nextEntitlementId = value;
                          setSelectedCompanyEntitlementId(nextEntitlementId);
                          setFormState((current) =>
                            current
                              ? {
                                  ...current,
                                  companyEntitlementId: nextEntitlementId,
                                  affectsVersionId: "",
                                }
                              : current,
                          );
                        }}
                        required
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue placeholder={t("Select entitlement")} />
                        </SelectTrigger>
                        <SelectContent>
                          {(bootstrap.companyEntitlements || []).map(
                            (entry: CompanyEntitlementOption) => (
                              <SelectItem
                                key={entry.id}
                                value={String(entry.id)}
                              >
                                {entry.name}
                                {!hideEntitlementLevel && entry.levelName
                                  ? ` • ${entry.levelName}`
                                  : ""}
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
                        <SelectTrigger className="w-full">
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
                        <TranslatedText text="Affects Version" />
                      </FieldLabel>
                      <Select
                        value={formState.affectsVersionId || undefined}
                        onValueChange={(value) =>
                          updateFormState("affectsVersionId", value)
                        }
                      >
                        <SelectTrigger className="w-full">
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
                                {version.date ? ` (${version.date})` : ""}
                              </SelectItem>
                            ),
                          )}
                        </SelectContent>
                      </Select>
                    </Field>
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
                      editable
                    />
                  </div>

                  <Field>
                    <FieldLabel>
                      <TranslatedText text="Message" />{" "}
                      <span className="text-destructive">*</span>
                    </FieldLabel>
                    <LexicalEditor
                      value={formState.message}
                      onChange={(value) => updateFormState("message", value)}
                      inputRef={messageInputRef}
                      rows={10}
                      required
                      ticketSuggestApiBase={ticketSuggestApiBase}
                    />
                  </Field>
                  <MessageVisibilityField
                    role={sessionState.data?.role}
                    checked={formState.isPublic}
                    onCheckedChange={(checked) =>
                      updateFormState("isPublic", checked)
                    }
                  />
                </>
              )}
            </div>

            <AttachmentPicker files={files} onFilesChange={setFiles} />

            {saveState.error && (
              <p className="text-sm font-medium text-destructive">
                {saveState.error}
              </p>
            )}

            <div className="flex items-center justify-end space-x-3 pt-4">
              <Button type="submit" disabled={saveState.saving}>
                {saveState.saving ? t("Creating...") : t("Create")}
              </Button>
            </div>
          </form>
        )}
      </DataState>
    </section>
  );
}
