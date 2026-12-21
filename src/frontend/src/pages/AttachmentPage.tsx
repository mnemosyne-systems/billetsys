/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import { useParams } from "react-router-dom";
import DataState from "../components/common/DataState";
import useJson from "../hooks/useJson";
import type { SessionPageProps } from "../types/app";
import type { AttachmentDetail } from "../types/domain";
import { Card, CardContent } from "../components/ui/card";
import { Button } from "../components/ui/button";
import PageHeader from "../components/layout/PageHeader";
import AsciinemaPlayer from "../components/common/AsciinemaPlayer";
import useAttachmentFile, {
  attachmentDataPath,
  downloadOnClick,
} from "../hooks/useAttachmentFile";

function isAsciinema(mimeType?: string, name?: string): boolean {
  const mt = (mimeType || "").toLowerCase();
  const n = (name || "").toLowerCase();
  return mt === "application/x-asciinema" || n.endsWith(".cast");
}

function isPdf(mimeType?: string, name?: string): boolean {
  return (
    (mimeType || "").toLowerCase() === "application/pdf" ||
    (name || "").toLowerCase().endsWith(".pdf")
  );
}

export default function AttachmentPage(props: SessionPageProps) {
  const { t } = useTranslation();
  void props;
  const { id } = useParams();
  const attachmentState = useJson<AttachmentDetail>(
    id ? `/api/attachments/${id}` : null,
  );
  const attachment = attachmentState.data;
  const dataPath = attachment ? attachmentDataPath(attachment) : undefined;
  const pdf = isPdf(attachment?.mimeType, attachment?.name);
  const previewed =
    attachment?.image ||
    pdf ||
    isAsciinema(attachment?.mimeType, attachment?.name);
  const file = useAttachmentFile(
    previewed ? dataPath : null,
    pdf ? "application/pdf" : undefined,
  );
  const attachmentTitle = attachment?.ticketName
    ? `${attachment.ticketName}: ${attachment.name || "Attachment"}`
    : attachment?.name || "Attachment";
  return (
    <section className="w-full mt-4">
      <PageHeader title={attachmentTitle} titleClassName="text-3xl font-bold" />

      <DataState
        state={attachmentState}
        emptyMessage={t("Attachment not found.")}
      >
        {attachment && (
          <div className="space-y-6">
            {previewed && !file.url ? (
              <p className="text-sm text-muted-foreground">
                {file.error
                  ? t("Preview unavailable.")
                  : t("Loading preview...")}
              </p>
            ) : attachment.image && file.url ? (
              <Card>
                <CardContent className="p-0 overflow-hidden rounded-lg flex items-center justify-center bg-muted/10 border-none shadow-none">
                  <img
                    src={file.url}
                    alt={attachment.name}
                    className="max-w-full h-auto object-contain max-h-[80vh] rounded-lg"
                  />
                </CardContent>
              </Card>
            ) : pdf && file.url ? (
              <Card>
                <CardContent className="p-0 overflow-hidden rounded-lg">
                  <embed
                    type="application/pdf"
                    src={file.url}
                    title={attachment.name}
                    className="h-[80vh] w-full"
                  />
                </CardContent>
              </Card>
            ) : file.url ? (
              <Card>
                <CardContent className="p-0 overflow-hidden rounded-lg">
                  <AsciinemaPlayer src={file.url} />
                </CardContent>
              </Card>
            ) : (
              <Card>
                <CardContent className="p-0">
                  <pre className="p-4 overflow-x-auto text-sm font-mono bg-muted/10 rounded-lg whitespace-pre-wrap break-words">
                    {(attachment.lines || [])
                      .map((line) => line.content)
                      .join("\n") ||
                      attachment.messageBody ||
                      ""}
                  </pre>
                </CardContent>
              </Card>
            )}

            <div className="text-sm text-muted-foreground flex items-center space-x-2">
              <span className="font-medium bg-muted px-2 py-0.5 rounded-md text-xs border">
                {attachment.mimeType || t("Unknown Type")}
              </span>
              {attachment.sizeLabel && <span>{attachment.sizeLabel}</span>}
            </div>

            {dataPath && (
              <div className="flex items-center justify-end pt-4">
                <Button asChild>
                  <a
                    href={dataPath}
                    onClick={downloadOnClick(dataPath, attachment.name)}
                  >
                    <TranslatedText text="Download" />
                  </a>
                </Button>
              </div>
            )}
          </div>
        )}
      </DataState>
    </section>
  );
}
