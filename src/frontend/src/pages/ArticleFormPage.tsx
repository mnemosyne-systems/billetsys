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
import { useNavigate, useParams } from "react-router-dom";
import { toast } from "sonner";
import useJson from "../hooks/useJson";
import useSubmissionGuard from "../hooks/useSubmissionGuard";
import useNumberShortcuts from "../hooks/useNumberShortcuts";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import LexicalEditor from "../components/editor/LexicalEditor";
import AttachmentPicker from "../components/common/AttachmentPicker";
import { postMultipart } from "../utils/api";
import { resolvePostRedirectPath } from "../utils/routing";
import { DeleteArticleButton } from "./ArticleDetailPage";
import type { FormMode, SessionPageProps } from "../types/app";
import type { ArticleRecord } from "../types/domain";
import { Button } from "../components/ui/button";
import { Field, FieldLabel } from "../components/ui/field";
import { Input } from "../components/ui/input";

interface ArticleFormState {
  title: string;
  tags: string;
  body: string;
}

interface ArticleFormPageProps extends SessionPageProps {
  mode: FormMode;
}

export default function ArticleFormPage({ mode }: ArticleFormPageProps) {
  const { t } = useTranslation();
  const navigate = useNavigate();

  const { id } = useParams();
  const articleState = useJson<ArticleRecord>(
    mode === "edit" && id ? `/api/articles/${id}` : "/api/articles/bootstrap",
  );
  const article = articleState.data;
  const [formState, setFormState] = useState<ArticleFormState | null>(null);
  const [saveState, setSaveState] = useState({ saving: false, error: "" });
  const [files, setFiles] = useState<File[]>([]);
  const bodyInputRef = useRef<HTMLTextAreaElement | null>(null);
  const submissionGuard = useSubmissionGuard();
  const isEdit = mode === "edit";

  useNumberShortcuts({ enableFieldJumps: true });

  const updateFormState = (field: keyof ArticleFormState, value: string) => {
    if (saveState.error) {
      setSaveState((current) => ({ ...current, error: "" }));
    }
    setFormState((current) =>
      current ? { ...current, [field]: value } : current,
    );
  };

  useEffect(() => {
    if (!article) {
      return;
    }
    if (isEdit) {
      setFormState({
        title: article.title || "",
        tags: article.tags || "",
        body: article.body || "",
      });
      return;
    }
    setFormState({ title: "", tags: "", body: "" });
  }, [article, isEdit]);

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!formState || !submissionGuard.tryEnter()) {
      return;
    }
    try {
      setSaveState({ saving: true, error: "" });
      const response = await postMultipart(
        isEdit ? `/articles/${id}` : "/articles",
        [
          ["title", formState.title],
          ["tags", formState.tags],
          ["body", formState.body],
          ...files.map((file): ["attachments", File] => ["attachments", file]),
        ],
      );
      toast.success(
        isEdit
          ? "Article updated successfully."
          : "Article created successfully.",
      );
      navigate(
        await resolvePostRedirectPath(
          response,
          isEdit && id ? `/articles/${id}` : "/articles",
        ),
      );
    } catch (error: unknown) {
      setSaveState({
        saving: false,
        error:
          error instanceof Error ? error.message : t("Unable to save article."),
      });
      toast.error(
        error instanceof Error ? error.message : t("Unable to save article."),
      );
      return;
    } finally {
      submissionGuard.exit();
    }
    setSaveState({ saving: false, error: "" });
  };

  return (
    <section className="w-full mt-4">
      <DataState state={articleState} emptyMessage={t("Article unavailable.")}>
        {formState && article && article.canEdit && (
          <>
            <PageHeader
              title={isEdit ? formState.title || t("Edit") : t("New article")}
            />
            <div className="w-full">
              <form onSubmit={submit}>
                <div className="grid gap-6 md:grid-cols-2 pb-6 pt-2">
                  <Field>
                    <FieldLabel className="text-muted-foreground">
                      <TranslatedText text="Title" />
                    </FieldLabel>
                    <Input
                      value={formState.title}
                      onChange={(event) =>
                        updateFormState("title", event.target.value)
                      }
                      className="bg-background shadow-sm"
                      required
                      data-shortcut-index="1"
                    />
                    <p className="mt-1 text-xs text-muted-foreground">
                      <TranslatedText text="Article titles must be unique." />
                    </p>
                  </Field>
                  <Field>
                    <FieldLabel className="text-muted-foreground">
                      <TranslatedText text="Tags" />
                    </FieldLabel>
                    <Input
                      value={formState.tags}
                      onChange={(event) =>
                        updateFormState("tags", event.target.value)
                      }
                      className="bg-background shadow-sm"
                      data-shortcut-index="2"
                    />
                  </Field>
                  <Field className="md:col-span-2 mt-2">
                    <FieldLabel className="text-muted-foreground">
                      <TranslatedText text="Body" />
                    </FieldLabel>
                    <div className="mt-2">
                      <LexicalEditor
                        value={formState.body}
                        onChange={(value) => updateFormState("body", value)}
                        inputRef={bodyInputRef}
                        rows={16}
                        required
                        data-shortcut-index="3"
                      />
                    </div>
                  </Field>

                  <div className="md:col-span-2 mt-2">
                    <AttachmentPicker
                      files={files}
                      onFilesChange={setFiles}
                      existingAttachments={article.attachments || []}
                    />
                  </div>
                </div>

                {saveState.error && (
                  <p className="text-sm font-medium text-destructive">
                    {saveState.error}
                  </p>
                )}

                <div className="flex items-center justify-between py-6 mt-4">
                  <div>
                    {isEdit && article.id && article.canDelete && (
                      <DeleteArticleButton
                        articleId={article.id}
                        label="Delete"
                      />
                    )}
                  </div>
                  <Button
                    type="submit"
                    disabled={saveState.saving}
                    className="px-8"
                  >
                    {saveState.saving
                      ? t("Saving...")
                      : isEdit
                        ? t("Save")
                        : t("Create")}
                  </Button>
                </div>
              </form>
            </div>
          </>
        )}
      </DataState>
    </section>
  );
}
