/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { TranslatedText } from "../../i18n/TranslatedText";
import { useTranslation } from "react-i18next";
import type { Role } from "../../types/app";
import type { NamedEntity, VersionInfo } from "../../types/domain/common";
import {
  ADVANCED_SEARCH_ANY,
  advancedSearchCapabilities,
  advancedSearchStatuses,
  type AdvancedSearchBootstrap,
  type AdvancedSearchChip,
  type AdvancedSearchCustomFieldDraft,
  type AdvancedSearchDraft,
} from "../../utils/advancedSearch";
import { Button } from "../ui/button";
import { Checkbox } from "../ui/checkbox";
import {
  Field,
  FieldDescription,
  FieldError,
  FieldLabel,
  FieldTitle,
} from "../ui/field";
import { Input } from "../ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../ui/select";
import ActiveFilterChips from "./ActiveFilterChips";

interface AdvancedSearchFiltersProps {
  role?: Role;
  bootstrap?: AdvancedSearchBootstrap;
  draft: AdvancedSearchDraft;
  errors: Record<string, string>;
  chips: AdvancedSearchChip[];
  onChange: (draft: AdvancedSearchDraft) => void;
  onApply: () => void;
  onReset: () => void;
  onRemoveChip: (chipId: string) => void;
  /** Set when the filters are shown in a dialog that can be cancelled. */
  onCancel?: () => void;
}

export default function AdvancedSearchFilters({
  role,
  bootstrap,
  draft,
  errors,
  chips,
  onChange,
  onApply,
  onReset,
  onRemoveChip,
  onCancel,
}: AdvancedSearchFiltersProps) {
  const { t } = useTranslation();
  const capabilities = advancedSearchCapabilities(role);
  const categories = bootstrap?.categories || [];
  const companies = bootstrap?.companies || [];
  const versions = bootstrap?.versions || [];
  const customFields = (bootstrap?.customFields || []).filter(
    (field) => field.active !== false,
  );

  function setDraft(patch: Partial<AdvancedSearchDraft>) {
    onChange({ ...draft, ...patch });
  }

  function updateCustomField(
    fieldId: string,
    patch: Partial<AdvancedSearchCustomFieldDraft>,
  ) {
    const current = draft.customFields[fieldId] || {
      value: "",
      from: "",
      to: "",
    };
    onChange({
      ...draft,
      customFields: {
        ...draft.customFields,
        [fieldId]: { ...current, ...patch },
      },
    });
  }

  function toggleStatus(status: string, checked: boolean) {
    setDraft({
      statuses: checked
        ? [...draft.statuses, status]
        : draft.statuses.filter((value) => value !== status),
    });
  }

  return (
    <section
      aria-label={t("Advanced search filters")}
      className={
        onCancel
          ? undefined
          : "mb-6 rounded-xl border bg-card p-4 text-card-foreground shadow-sm"
      }
    >
      <form
        className="space-y-5"
        onSubmit={(event) => {
          event.preventDefault();
          onApply();
        }}
      >
        {!onCancel && (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-[var(--color-section-header)]">
              <TranslatedText text="Advanced search" />{" "}
            </h2>
            <p className="text-xs text-muted-foreground">
              <TranslatedText text="Combine any filters. Empty filters are ignored." />{" "}
            </p>
          </div>
        )}

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          <Field className="sm:col-span-2">
            <FieldLabel htmlFor="advanced-search-q">
              {" "}
              <TranslatedText text="Search text" />{" "}
            </FieldLabel>
            <Input
              id="advanced-search-q"
              value={draft.q}
              onChange={(event) => setDraft({ q: event.target.value })}
              placeholder={t("Ticket name, title, or message text")}
            />
            <FieldDescription>
              <TranslatedText text="Matches the ticket name, title, and visible message bodies." />{" "}
            </FieldDescription>
          </Field>

          <Field className="sm:col-span-2">
            <FieldTitle id="advanced-search-status-label">
              {" "}
              <TranslatedText text="Status" />{" "}
            </FieldTitle>
            <div
              role="group"
              aria-labelledby="advanced-search-status-label"
              className="flex flex-wrap gap-x-4 gap-y-2"
            >
              {advancedSearchStatuses(role).map((status) => (
                <label key={status} className="flex items-center gap-2 text-sm">
                  <Checkbox
                    checked={draft.statuses.includes(status)}
                    onCheckedChange={(checked) =>
                      toggleStatus(status, checked === true)
                    }
                  />
                  {t(status)}
                </label>
              ))}
            </div>
          </Field>

          <Field>
            <FieldLabel htmlFor="advanced-search-category">
              {" "}
              <TranslatedText text="Category" />{" "}
            </FieldLabel>
            <Select
              value={draft.categoryId || ADVANCED_SEARCH_ANY}
              onValueChange={(value) =>
                setDraft({
                  categoryId: value === ADVANCED_SEARCH_ANY ? "" : value,
                })
              }
            >
              <SelectTrigger id="advanced-search-category" className="w-full">
                <SelectValue placeholder={t("Any category")} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ADVANCED_SEARCH_ANY}>
                  <TranslatedText text="Any category" />{" "}
                </SelectItem>
                {categories.map((category: NamedEntity) => (
                  <SelectItem key={category.id} value={String(category.id)}>
                    {category.name || String(category.id)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>

          {capabilities.companyFilters && (
            <>
              <Field>
                <FieldLabel htmlFor="advanced-search-company">
                  <TranslatedText text="Company" />{" "}
                </FieldLabel>
                <Select
                  value={draft.companyId || ADVANCED_SEARCH_ANY}
                  onValueChange={(value) =>
                    setDraft({
                      companyId: value === ADVANCED_SEARCH_ANY ? "" : value,
                    })
                  }
                >
                  <SelectTrigger
                    id="advanced-search-company"
                    className="w-full"
                  >
                    <SelectValue placeholder={t("Any company")} />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={ADVANCED_SEARCH_ANY}>
                      <TranslatedText text="Any company" />{" "}
                    </SelectItem>
                    {companies.map((company: NamedEntity) => (
                      <SelectItem key={company.id} value={String(company.id)}>
                        {company.name || String(company.id)}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </Field>

              <Field>
                <FieldLabel htmlFor="advanced-search-entitlement">
                  <TranslatedText text="Entitlement name" />{" "}
                </FieldLabel>
                <Input
                  id="advanced-search-entitlement"
                  value={draft.entitlementName}
                  onChange={(event) =>
                    setDraft({ entitlementName: event.target.value })
                  }
                  placeholder={t("Exact entitlement name")}
                />
                <FieldDescription>
                  <TranslatedText text="Matches the entitlement name exactly." />{" "}
                </FieldDescription>
              </Field>

              <Field>
                <FieldLabel htmlFor="advanced-search-level">
                  <TranslatedText text="Level name" />{" "}
                </FieldLabel>
                <Input
                  id="advanced-search-level"
                  value={draft.levelName}
                  onChange={(event) =>
                    setDraft({ levelName: event.target.value })
                  }
                  placeholder={t("Exact support level name")}
                />
                <FieldDescription>
                  <TranslatedText text="Matches the support level name exactly." />{" "}
                </FieldDescription>
              </Field>

              <Field>
                <FieldLabel htmlFor="advanced-search-support-user">
                  <TranslatedText text="Assigned support" />{" "}
                </FieldLabel>
                <Input
                  id="advanced-search-support-user"
                  value={draft.supportUser}
                  onChange={(event) =>
                    setDraft({ supportUser: event.target.value })
                  }
                  placeholder={t("Name or email contains")}
                />
              </Field>
            </>
          )}

          {capabilities.tamFilter && (
            <Field>
              <FieldLabel htmlFor="advanced-search-tam-user">
                <TranslatedText text="TAM user" />{" "}
              </FieldLabel>
              <Input
                id="advanced-search-tam-user"
                value={draft.tamUser}
                onChange={(event) => setDraft({ tamUser: event.target.value })}
                placeholder={t("Name or email contains")}
              />
            </Field>
          )}

          <Field>
            <FieldLabel htmlFor="advanced-search-affects-version">
              <TranslatedText text="Affects version" />{" "}
            </FieldLabel>
            <Select
              value={draft.affectsVersionId || ADVANCED_SEARCH_ANY}
              onValueChange={(value) =>
                setDraft({
                  affectsVersionId: value === ADVANCED_SEARCH_ANY ? "" : value,
                })
              }
            >
              <SelectTrigger
                id="advanced-search-affects-version"
                className="w-full"
              >
                <SelectValue placeholder={t("Any version")} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ADVANCED_SEARCH_ANY}>
                  {" "}
                  <TranslatedText text="Any version" />{" "}
                </SelectItem>
                {versions.map((version: VersionInfo) => (
                  <SelectItem key={version.id} value={String(version.id)}>
                    {version.name || String(version.id)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>

          <Field>
            <FieldLabel htmlFor="advanced-search-resolved-version">
              <TranslatedText text="Resolved version" />{" "}
            </FieldLabel>
            <Select
              value={draft.resolvedVersionId || ADVANCED_SEARCH_ANY}
              onValueChange={(value) =>
                setDraft({
                  resolvedVersionId: value === ADVANCED_SEARCH_ANY ? "" : value,
                })
              }
            >
              <SelectTrigger
                id="advanced-search-resolved-version"
                className="w-full"
              >
                <SelectValue placeholder={t("Any version")} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ADVANCED_SEARCH_ANY}>
                  {" "}
                  <TranslatedText text="Any version" />{" "}
                </SelectItem>
                {versions.map((version: VersionInfo) => (
                  <SelectItem key={version.id} value={String(version.id)}>
                    {version.name || String(version.id)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>

          <DateRangeField
            idPrefix="advanced-search-activity"
            label="Activity date"
            from={draft.activityFrom}
            to={draft.activityTo}
            error={errors.activity}
            onChange={(from, to) =>
              setDraft({ activityFrom: from, activityTo: to })
            }
          />

          <DateRangeField
            idPrefix="advanced-search-created"
            label="Created date"
            from={draft.createdFrom}
            to={draft.createdTo}
            error={errors.created}
            onChange={(from, to) =>
              setDraft({ createdFrom: from, createdTo: to })
            }
          />

          <DateRangeField
            idPrefix="advanced-search-resolved"
            label="Resolved date"
            from={draft.resolvedFrom}
            to={draft.resolvedTo}
            error={errors.resolved}
            onChange={(from, to) =>
              setDraft({ resolvedFrom: from, resolvedTo: to })
            }
          />
        </div>

        {customFields.length > 0 && (
          <div className="space-y-4 border-t pt-4">
            <h3 className="text-sm font-semibold text-[var(--color-section-header)]">
              <TranslatedText text="Custom fields" />{" "}
            </h3>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
              {customFields.map((field) => {
                const fieldId = String(field.id);
                const value = draft.customFields[fieldId] || {
                  value: "",
                  from: "",
                  to: "",
                };
                const error = errors[`cf.${fieldId}`];
                const type = String(field.fieldType).toUpperCase();

                if (type === "SELECT") {
                  return (
                    <Field key={fieldId}>
                      <FieldLabel
                        htmlFor={`advanced-search-cf-${fieldId}-value`}
                      >
                        {field.name}
                      </FieldLabel>
                      <Select
                        value={value.value || ADVANCED_SEARCH_ANY}
                        onValueChange={(nextValue) =>
                          updateCustomField(fieldId, {
                            value:
                              nextValue === ADVANCED_SEARCH_ANY
                                ? ""
                                : nextValue,
                          })
                        }
                      >
                        <SelectTrigger
                          id={`advanced-search-cf-${fieldId}-value`}
                          className="w-full"
                          aria-invalid={Boolean(error) || undefined}
                        >
                          <SelectValue placeholder={t("Any value")} />
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value={ADVANCED_SEARCH_ANY}>
                            <TranslatedText text="Any value" />{" "}
                          </SelectItem>
                          {(field.options || []).map((option) => (
                            <SelectItem key={option} value={option}>
                              {option}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                      <FieldError>{t(error || "")}</FieldError>
                    </Field>
                  );
                }

                if (type === "NUMBER") {
                  return (
                    <Field key={fieldId} className="sm:col-span-2">
                      <FieldTitle>{field.name}</FieldTitle>
                      <div className="grid grid-cols-1 gap-2 sm:grid-cols-3">
                        <div className="space-y-1">
                          <label
                            htmlFor={`advanced-search-cf-${fieldId}-value`}
                            className="text-xs text-muted-foreground"
                          >
                            <TranslatedText text="Exact" />{" "}
                          </label>
                          <Input
                            id={`advanced-search-cf-${fieldId}-value`}
                            type="number"
                            step="any"
                            inputMode="decimal"
                            value={value.value}
                            onChange={(event) =>
                              updateCustomField(fieldId, {
                                value: event.target.value,
                              })
                            }
                            aria-invalid={Boolean(error) || undefined}
                          />
                        </div>
                        <div className="space-y-1">
                          <label
                            htmlFor={`advanced-search-cf-${fieldId}-from`}
                            className="text-xs text-muted-foreground"
                          >
                            <TranslatedText text="From" />{" "}
                          </label>
                          <Input
                            id={`advanced-search-cf-${fieldId}-from`}
                            type="number"
                            step="any"
                            inputMode="decimal"
                            value={value.from}
                            onChange={(event) =>
                              updateCustomField(fieldId, {
                                from: event.target.value,
                              })
                            }
                            aria-invalid={Boolean(error) || undefined}
                          />
                        </div>
                        <div className="space-y-1">
                          <label
                            htmlFor={`advanced-search-cf-${fieldId}-to`}
                            className="text-xs text-muted-foreground"
                          >
                            <TranslatedText text="To" />{" "}
                          </label>
                          <Input
                            id={`advanced-search-cf-${fieldId}-to`}
                            type="number"
                            step="any"
                            inputMode="decimal"
                            value={value.to}
                            onChange={(event) =>
                              updateCustomField(fieldId, {
                                to: event.target.value,
                              })
                            }
                            aria-invalid={Boolean(error) || undefined}
                          />
                        </div>
                      </div>
                      <FieldError>{t(error || "")}</FieldError>
                    </Field>
                  );
                }

                if (type === "DATE") {
                  return (
                    <Field key={fieldId} className="sm:col-span-2">
                      <FieldTitle>{field.name}</FieldTitle>
                      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                        <div className="space-y-1">
                          <label
                            htmlFor={`advanced-search-cf-${fieldId}-from`}
                            className="text-xs text-muted-foreground"
                          >
                            <TranslatedText text="From" />{" "}
                          </label>
                          <Input
                            id={`advanced-search-cf-${fieldId}-from`}
                            type="date"
                            value={value.from}
                            onChange={(event) =>
                              updateCustomField(fieldId, {
                                from: event.target.value,
                              })
                            }
                            aria-invalid={Boolean(error) || undefined}
                          />
                        </div>
                        <div className="space-y-1">
                          <label
                            htmlFor={`advanced-search-cf-${fieldId}-to`}
                            className="text-xs text-muted-foreground"
                          >
                            <TranslatedText text="To" />{" "}
                          </label>
                          <Input
                            id={`advanced-search-cf-${fieldId}-to`}
                            type="date"
                            value={value.to}
                            onChange={(event) =>
                              updateCustomField(fieldId, {
                                to: event.target.value,
                              })
                            }
                            aria-invalid={Boolean(error) || undefined}
                          />
                        </div>
                      </div>
                      <FieldError>{t(error || "")}</FieldError>
                    </Field>
                  );
                }

                return (
                  <Field key={fieldId}>
                    <FieldLabel htmlFor={`advanced-search-cf-${fieldId}-value`}>
                      {field.name}
                    </FieldLabel>
                    <Input
                      id={`advanced-search-cf-${fieldId}-value`}
                      value={value.value}
                      onChange={(event) =>
                        updateCustomField(fieldId, {
                          value: event.target.value,
                        })
                      }
                      placeholder={t("Contains text")}
                      aria-invalid={Boolean(error) || undefined}
                    />
                    <FieldError>{t(error || "")}</FieldError>
                  </Field>
                );
              })}
            </div>
          </div>
        )}

        <div className="flex flex-wrap items-center gap-2 border-t pt-4">
          <Button type="submit">
            {" "}
            <TranslatedText text={onCancel ? "Apply" : "Search"} />{" "}
          </Button>
          <Button type="button" variant="secondary" onClick={onReset}>
            <TranslatedText text={onCancel ? "Clear" : "Reset"} />{" "}
          </Button>
          {onCancel && (
            <Button type="button" variant="outline" onClick={onCancel}>
              <TranslatedText text="Cancel" />
            </Button>
          )}
        </div>

        {chips.length > 0 && (
          <ActiveFilterChips chips={chips} onRemoveChip={onRemoveChip} />
        )}
      </form>
    </section>
  );
}

interface DateRangeFieldProps {
  idPrefix: string;
  label: string;
  from: string;
  to: string;
  error?: string;
  onChange: (from: string, to: string) => void;
}

function DateRangeField({
  idPrefix,
  label,
  from,
  to,
  error,
  onChange,
}: DateRangeFieldProps) {
  const { t } = useTranslation();
  return (
    <Field className="sm:col-span-2">
      <FieldTitle>{t(label)}</FieldTitle>
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
        <div className="space-y-1">
          <label
            htmlFor={`${idPrefix}-from`}
            className="text-xs text-muted-foreground"
          >
            <TranslatedText text="From" />{" "}
          </label>
          <Input
            id={`${idPrefix}-from`}
            type="date"
            value={from}
            onChange={(event) => onChange(event.target.value, to)}
            aria-invalid={Boolean(error) || undefined}
          />
        </div>
        <div className="space-y-1">
          <label
            htmlFor={`${idPrefix}-to`}
            className="text-xs text-muted-foreground"
          >
            <TranslatedText text="To" />{" "}
          </label>
          <Input
            id={`${idPrefix}-to`}
            type="date"
            value={to}
            onChange={(event) => onChange(from, event.target.value)}
            aria-invalid={Boolean(error) || undefined}
          />
        </div>
      </div>
      <FieldError>{t(error || "")}</FieldError>
    </Field>
  );
}
