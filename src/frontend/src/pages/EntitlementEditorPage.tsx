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
import { useNavigate, useParams } from "react-router-dom";
import LexicalEditor from "../components/editor/LexicalEditor";
import PageHeader from "../components/layout/PageHeader";
import useJson from "../hooks/useJson";
import useSubmissionGuard from "../hooks/useSubmissionGuard";
import { toast } from "sonner";
import DataState from "../components/common/DataState";
import { postForm } from "../utils/api";
import { resolvePostRedirectPath } from "../utils/routing";
import type { FormMode, SessionPageProps } from "../types/app";
import type { EntitlementRecord, LevelRecord } from "../types/domain";
import type { FormEntries } from "../utils/api";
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
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "../components/ui/table";

interface EntitlementVersionForm {
  id: string;
  name: string;
  date: string;
}

interface EntitlementFormState {
  name: string;
  description: string;
  selectedLevelIds: Array<string | number>;
  versions: EntitlementVersionForm[];
}

interface EntitlementFormPageProps extends SessionPageProps {
  mode: FormMode;
}

interface EntitlementFormBootstrap extends EntitlementRecord {
  selectedLevelIds?: Array<string | number>;
  todayDate?: string;
}

export default function EntitlementEditorPage({
  mode,
}: EntitlementFormPageProps) {
  const { t } = useTranslation();
  const navigate = useNavigate();

  const { id } = useParams();
  const entitlementState = useJson<EntitlementFormBootstrap>(
    mode === "edit" && id
      ? `/api/entitlements/${id}`
      : "/api/entitlements/bootstrap",
  );
  const entitlement = entitlementState.data;
  const supportLevels = (entitlement?.supportLevels || []) as LevelRecord[];
  const [formState, setFormState] = useState<EntitlementFormState | null>(null);
  const [saveState, setSaveState] = useState({ saving: false, error: "" });
  const submissionGuard = useSubmissionGuard();
  const isEdit = mode === "edit";

  const updateFormState = <K extends keyof EntitlementFormState>(
    field: K,
    value: EntitlementFormState[K],
  ) => {
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
  };

  useEffect(() => {
    if (!entitlement) {
      return;
    }
    if (isEdit) {
      setFormState({
        name: entitlement.name || "",
        description: entitlement.description || "",
        selectedLevelIds: entitlement.selectedLevelIds || [],
        versions:
          entitlement.versions?.map((version) => ({
            id: version.id ? String(version.id) : "",
            name: version.name || "",
            date: version.date || "",
          })) || [],
      });
      return;
    }
    setFormState({
      name: "",
      description: "",
      selectedLevelIds: [],
      versions: [{ id: "", name: "", date: entitlement.todayDate || "" }],
    });
  }, [entitlement, isEdit]);

  const toggleLevel = (levelId: string | number) => {
    setFormState((current) =>
      current
        ? {
            ...current,
            selectedLevelIds: current.selectedLevelIds.includes(levelId)
              ? current.selectedLevelIds.filter(
                  (existing) => existing !== levelId,
                )
              : [...current.selectedLevelIds, levelId],
          }
        : current,
    );
  };

  const updateVersion = (
    index: number,
    field: keyof EntitlementVersionForm,
    value: string,
  ) => {
    setFormState((current) =>
      current
        ? {
            ...current,
            versions: current.versions.map((version, versionIndex) =>
              versionIndex === index ? { ...version, [field]: value } : version,
            ),
          }
        : current,
    );
  };

  const addVersion = () => {
    setFormState((current) =>
      current
        ? {
            ...current,
            versions: [
              ...current.versions,
              { id: "", name: "", date: entitlement?.todayDate || "" },
            ],
          }
        : current,
    );
  };

  const removeVersion = (index: number) => {
    setFormState((current) =>
      current
        ? {
            ...current,
            versions: current.versions.filter(
              (_, versionIndex) => versionIndex !== index,
            ),
          }
        : current,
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
        ["name", formState.name],
        ["description", formState.description],
        ...formState.selectedLevelIds.map((levelId): [string, string] => [
          "levelIds",
          String(levelId),
        ]),
        ...formState.versions.flatMap((version): [string, string][] => [
          ["versionIds", version.id || ""],
          ["versionNames", version.name],
          ["versionDates", version.date],
        ]),
      ];
      const response = await postForm(
        isEdit ? `/entitlements/${id}` : "/entitlements",
        entries,
      );
      toast.success(
        isEdit
          ? "Entitlement updated successfully."
          : "Entitlement created successfully.",
      );
      navigate(await resolvePostRedirectPath(response, "/entitlements"));
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error
            ? error.message
            : t("Unable to save entitlement."),
      });
      toast.error(
        error instanceof Error
          ? error.message
          : t("Unable to save entitlement."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  const deleteEntitlement = async () => {
    if (!id || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const response = await postForm(`/entitlements/${id}/delete`, []);
      toast.success(t("Entitlement deleted."));
      navigate(await resolvePostRedirectPath(response, "/entitlements"));
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error
            ? error.message
            : t("Unable to delete entitlement."),
      });
      toast.error(
        error instanceof Error
          ? error.message
          : t("Unable to delete entitlement."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  return (
    <section className="w-full mt-4">
      <DataState
        state={entitlementState}
        emptyMessage={t("Entitlement not found.")}
      >
        {formState && entitlement && (
          <form className="space-y-6 pb-20" onSubmit={submit}>
            <PageHeader
              title={
                isEdit && entitlement
                  ? entitlement.name || t("Edit")
                  : t("New entitlement")
              }
            />
            <div className="space-y-6">
              <div className="grid gap-6">
                <Field>
                  <FieldLabel className="text-[var(--color-header-bg)]">
                    <TranslatedText text="Name" />{" "}
                    <span className="text-destructive">*</span>
                  </FieldLabel>
                  <Input
                    value={formState.name}
                    onChange={(event) =>
                      updateFormState("name", event.target.value)
                    }
                    required
                  />
                </Field>
                <Field>
                  <FieldLabel className="text-[var(--color-header-bg)]">
                    <TranslatedText text="Description" />{" "}
                    <span className="text-destructive">*</span>
                  </FieldLabel>
                  <LexicalEditor
                    value={formState.description}
                    onChange={(value) => updateFormState("description", value)}
                    rows={10}
                    required
                  />
                </Field>
              </div>

              <div className="space-y-3">
                <div className="text-sm font-medium text-[var(--color-header-bg)]">
                  <TranslatedText text="Levels" />
                </div>
                <Table className="w-full table-fixed">
                  <TableHeader>
                    <TableRow>
                      <TableHead className="w-16 text-[var(--color-header-bg)]">
                        <TranslatedText text="Use" />
                      </TableHead>
                      <TableHead className="w-[40%] text-[var(--color-header-bg)]">
                        <TranslatedText text="Level" />
                      </TableHead>
                      <TableHead className="w-[60%] text-[var(--color-header-bg)]">
                        <TranslatedText text="Hours" />
                      </TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {supportLevels.map((level) => (
                      <TableRow key={level.id}>
                        <TableCell className="w-16 align-middle">
                          <input
                            type="checkbox"
                            className="h-4 w-4 rounded border-primary text-primary focus:ring-primary"
                            checked={formState.selectedLevelIds.includes(
                              level.id,
                            )}
                            onChange={() => toggleLevel(level.id)}
                            aria-label={`Select ${level.name}`}
                          />
                        </TableCell>
                        <TableCell className="w-[40%] font-medium align-middle">
                          {level.name}
                        </TableCell>
                        <TableCell className="w-[60%] align-middle text-muted-foreground">
                          {level.fromLabel} - {level.toLabel}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
                {supportLevels.length === 0 && (
                  <p className="py-4 text-center text-sm italic text-muted-foreground">
                    <TranslatedText text="No levels available." />
                  </p>
                )}
              </div>

              <div className="space-y-3">
                <div className="flex items-center justify-between gap-4">
                  <div className="text-sm font-medium text-[var(--color-header-bg)]">
                    <TranslatedText text="Versions" />
                  </div>
                </div>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={addVersion}
                >
                  <TranslatedText text="Add" />
                </Button>
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead className="text-[var(--color-header-bg)]">
                        <TranslatedText text="Version" />
                      </TableHead>
                      <TableHead className="text-[var(--color-header-bg)]">
                        <TranslatedText text="Date" />
                      </TableHead>
                      <TableHead className="w-24 text-[var(--color-header-bg)]">
                        <TranslatedText text="Actions" />
                      </TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {formState.versions.map((version, index) => (
                      <TableRow key={`${version.id || "new"}-${index}`}>
                        <TableCell>
                          <Field>
                            <FieldLabel className="sr-only">
                              <TranslatedText text="Version" />{" "}
                              <span className="text-destructive">*</span>
                            </FieldLabel>
                            <Input
                              value={version.name}
                              onChange={(event) =>
                                updateVersion(index, "name", event.target.value)
                              }
                              required
                            />
                          </Field>
                        </TableCell>
                        <TableCell>
                          <Field>
                            <FieldLabel className="sr-only">
                              <TranslatedText text="Date" />{" "}
                              <span className="text-destructive">*</span>
                            </FieldLabel>
                            <Input
                              type="date"
                              value={version.date}
                              onChange={(event) =>
                                updateVersion(index, "date", event.target.value)
                              }
                              required
                            />
                          </Field>
                        </TableCell>
                        <TableCell>
                          <Button
                            type="button"
                            variant="destructive"
                            onClick={() => removeVersion(index)}
                            disabled={formState.versions.length === 1}
                          >
                            <TranslatedText text="Remove" />
                          </Button>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
            </div>

            {/* ACTION BUTTONS */}
            <div className="flex items-center justify-end space-x-3 pt-4">
              {isEdit && (
                <AlertDialog>
                  <AlertDialogTrigger asChild>
                    <Button
                      type="button"
                      variant="destructive"
                      disabled={saveState.saving}
                      className="mr-auto"
                    >
                      <TranslatedText text="Delete" />
                    </Button>
                  </AlertDialogTrigger>
                  <AlertDialogContent>
                    <AlertDialogHeader>
                      <AlertDialogTitle>
                        <TranslatedText text="Are you sure?" />
                      </AlertDialogTitle>
                      <AlertDialogDescription>
                        <TranslatedText text="This action cannot be undone. This will permanently delete this entitlement." />{" "}
                      </AlertDialogDescription>
                    </AlertDialogHeader>
                    <AlertDialogFooter>
                      <AlertDialogCancel>
                        <TranslatedText text="Cancel" />
                      </AlertDialogCancel>
                      <AlertDialogAction
                        onClick={deleteEntitlement}
                        className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
                      >
                        <TranslatedText text="Delete" />
                      </AlertDialogAction>
                    </AlertDialogFooter>
                  </AlertDialogContent>
                </AlertDialog>
              )}
              <Button type="submit" disabled={saveState.saving}>
                {saveState.saving
                  ? t("Saving...")
                  : isEdit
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
