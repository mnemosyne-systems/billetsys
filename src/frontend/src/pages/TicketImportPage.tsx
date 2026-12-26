/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { Trans, useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import { FormEvent, useState } from "react";
import { toast } from "sonner";
import { FileSpreadsheet } from "lucide-react";
import { useNavigate } from "react-router-dom";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import { Badge } from "../components/ui/badge";
import { Button } from "../components/ui/button";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "../components/ui/card";
import { Field, FieldLabel } from "../components/ui/field";
import { Input } from "../components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "../components/ui/table";
import useJson from "../hooks/useJson";
import { postMultipart } from "../utils/api";
import type { FormEntries } from "../utils/api";
import { resolvePostRedirectPath, SmartLink } from "../utils/routing";
import { PATHS } from "../routes/paths";
import type { NamedEntity } from "../types/domain";

interface TicketImportFormat {
  id: string;
  label: string;
  submitPath: string;
  requiredColumns: string[];
  optionalColumns: string[];
}

interface TicketImportBootstrap {
  formats: TicketImportFormat[];
  companies: NamedEntity[];
  entitlements: NamedEntity[];
  timezones: string[];
  defaultTimezone: string;
}

interface TicketImportResult {
  rowNumber: number;
  sourceSystem: string;
  sourceKey: string;
  result: "created" | "skipped" | "failed";
  ticketId?: number | null;
  ticketName?: string | null;
  errorMessage?: string | null;
}

interface TicketImportSummary {
  batchId: number;
  sourceType: string;
  fileName?: string | null;
  status: string;
  rowCount: number;
  createdCount: number;
  skippedCount: number;
  failedCount: number;
  results: TicketImportResult[];
}

const DEFAULT_FORMAT = "csv";

export default function TicketImportPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [formatId, setFormatId] = useState(DEFAULT_FORMAT);
  const [companyId, setCompanyId] = useState("");
  const [companyEntitlementId, setCompanyEntitlementId] = useState("");
  const [timezone, setTimezone] = useState("");
  const [baseUrl, setBaseUrl] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [summary, setSummary] = useState<TicketImportSummary | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const bootstrapState = useJson<TicketImportBootstrap>(
    "/api/ticket-imports/bootstrap",
  );
  const bootstrap = bootstrapState.data;
  const entitlementsState = useJson<TicketImportBootstrap>(
    companyId
      ? `/api/ticket-imports/bootstrap?companyId=${encodeURIComponent(companyId)}`
      : null,
  );
  const entitlements = companyId
    ? entitlementsState.data?.entitlements || []
    : [];
  const entitlementsLoading = Boolean(companyId) && entitlementsState.loading;
  const selectedFormat = bootstrap?.formats?.find(
    (format) => format.id === formatId,
  );
  const isBugzilla = selectedFormat?.id === "bugzilla";
  const isJira = selectedFormat?.id === "jira";
  const requiresDestination = isBugzilla || isJira;
  const effectiveTimezone = timezone || bootstrap?.defaultTimezone || "UTC";

  const canSubmit =
    !!file &&
    !submitting &&
    (!requiresDestination || (!!companyId && !!companyEntitlementId));

  const changeFormat = (value: string) => {
    setFormatId(value);
    setFile(null);
    setSummary(null);
  };

  const changeCompany = (value: string) => {
    setCompanyId(value);
    setCompanyEntitlementId("");
    setSummary(null);
  };

  const submitImport = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!file || !canSubmit || !selectedFormat) {
      return;
    }
    setSubmitting(true);
    try {
      const entries: FormEntries = [["file", file]];
      if (requiresDestination) {
        entries.push(
          ["companyId", companyId],
          ["companyEntitlementId", companyEntitlementId],
        );
      }
      if (isBugzilla) {
        entries.push(
          ["timezone", effectiveTimezone],
          ["baseUrl", baseUrl.trim()],
        );
      }
      const response = await postMultipart(selectedFormat.submitPath, entries);
      if (
        response.type === "opaqueredirect" ||
        (response.status >= 300 && response.status < 400)
      ) {
        navigate(
          await resolvePostRedirectPath(response, PATHS.supportTicketsOpen),
        );
        return;
      }
      const contentType = response.headers.get("content-type") || "";
      if (!contentType.includes("application/json")) {
        throw new Error(t("Import did not return a JSON summary."));
      }
      const nextSummary = (await response.json()) as TicketImportSummary;
      setSummary(nextSummary);
      toast.success(t("Ticket import completed."));
    } catch (error) {
      toast.error(
        error instanceof Error ? error.message : t("Unable to import tickets."),
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <section className="w-full mt-4">
      <PageHeader title={t("Import")} />

      <DataState
        state={bootstrapState}
        emptyMessage={t("Import is unavailable.")}
      >
        <form onSubmit={submitImport} className="space-y-6 pb-20">
          <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_360px]">
            <Card>
              <CardHeader>
                <CardTitle>{selectedFormat?.label || t("Import")}</CardTitle>
              </CardHeader>
              <CardContent className="space-y-4">
                <Field>
                  <FieldLabel>
                    <TranslatedText text="Format" />
                  </FieldLabel>
                  <Select value={formatId} onValueChange={changeFormat}>
                    <SelectTrigger className="w-full">
                      <SelectValue placeholder={t("Select a format")} />
                    </SelectTrigger>
                    <SelectContent>
                      {(bootstrap?.formats || []).map((format) => (
                        <SelectItem key={format.id} value={format.id}>
                          {format.label}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>

                {requiresDestination && (
                  <div className="grid gap-4 sm:grid-cols-2">
                    <Field>
                      <FieldLabel>
                        <TranslatedText text="Company" />
                      </FieldLabel>
                      <Select value={companyId} onValueChange={changeCompany}>
                        <SelectTrigger className="w-full">
                          <SelectValue placeholder={t("Select a company")} />
                        </SelectTrigger>
                        <SelectContent>
                          {(bootstrap?.companies || []).map((company) => (
                            <SelectItem
                              key={company.id}
                              value={String(company.id)}
                            >
                              {company.name}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </Field>
                    <Field>
                      <FieldLabel>
                        <TranslatedText text="Entitlement" />
                      </FieldLabel>
                      <Select
                        value={companyEntitlementId}
                        onValueChange={setCompanyEntitlementId}
                        disabled={!companyId || entitlementsLoading}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue
                            placeholder={
                              entitlementsLoading
                                ? t("Loading entitlements...")
                                : t("Select an entitlement")
                            }
                          />
                        </SelectTrigger>
                        <SelectContent>
                          {entitlements.map((entitlement) => (
                            <SelectItem
                              key={entitlement.id}
                              value={String(entitlement.id)}
                            >
                              {entitlement.name}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                      {entitlementsState.error ? (
                        <p className="text-sm text-destructive">
                          {entitlementsState.error}
                        </p>
                      ) : null}
                    </Field>
                    {isBugzilla && (
                      <>
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Time zone" />
                          </FieldLabel>
                          <Select
                            value={effectiveTimezone}
                            onValueChange={setTimezone}
                          >
                            <SelectTrigger className="w-full">
                              <SelectValue
                                placeholder={t("Select a time zone")}
                              />
                            </SelectTrigger>
                            <SelectContent>
                              {(bootstrap?.timezones || []).map((zone) => (
                                <SelectItem key={zone} value={zone}>
                                  {zone}
                                </SelectItem>
                              ))}
                            </SelectContent>
                          </Select>
                        </Field>
                        <Field>
                          <FieldLabel>
                            <TranslatedText text="Bugzilla URL" />
                          </FieldLabel>
                          <Input
                            value={baseUrl}
                            onChange={(event) => setBaseUrl(event.target.value)}
                            placeholder="https://bugzilla.example.com"
                          />
                        </Field>
                      </>
                    )}
                  </div>
                )}

                <div className="flex items-start gap-4 rounded-sm border bg-muted/20 p-4">
                  <span className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-sm bg-sky-50 text-sky-700 ring-1 ring-sky-100">
                    <FileSpreadsheet className="h-5 w-5" />
                  </span>
                  <div className="space-y-1 text-sm">
                    <p className="font-medium text-foreground">
                      <TranslatedText text="Upload" />
                    </p>
                    <p className="leading-6 text-muted-foreground">
                      <TranslatedText text="Each row create one ticket and one initial message" />
                    </p>
                  </div>
                </div>

                <div className="space-y-2">
                  <p className="text-sm font-medium text-foreground">
                    <TranslatedText text="File" />
                  </p>
                  <Input
                    key={formatId}
                    type="file"
                    accept=".csv,text/csv"
                    onChange={(event) =>
                      setFile(event.target.files?.item(0) || null)
                    }
                  />
                  {file ? (
                    <p className="text-sm text-muted-foreground">{file.name}</p>
                  ) : null}
                </div>
              </CardContent>
            </Card>

            {selectedFormat && (
              <Card>
                <CardHeader>
                  <CardTitle>
                    <TranslatedText text="Columns" />
                  </CardTitle>
                </CardHeader>
                <CardContent className="space-y-4 text-sm">
                  <div>
                    <p className="mb-2 font-medium">
                      <TranslatedText text="Required" />
                    </p>
                    <div className="flex flex-wrap gap-2">
                      {selectedFormat.requiredColumns.map((column) => (
                        <Badge key={column} variant="secondary">
                          {column}
                        </Badge>
                      ))}
                    </div>
                  </div>
                  <div>
                    <p className="mb-2 font-medium">
                      <TranslatedText text="Optional" />
                    </p>
                    <div className="flex flex-wrap gap-2">
                      {selectedFormat.optionalColumns.map((column) => (
                        <Badge key={column} variant="outline">
                          {column}
                        </Badge>
                      ))}
                    </div>
                  </div>
                  {isBugzilla && (
                    <div className="space-y-2 border-t pt-4 leading-6 text-muted-foreground">
                      <p>
                        <Trans
                          i18nKey="Export with field names by removing <parameter>human=1</parameter> from the Bugzilla URL."
                          components={{
                            parameter: (
                              <span className="font-medium text-foreground" />
                            ),
                          }}
                        />
                      </p>
                      <p>
                        <TranslatedText text="Descriptions, comments and attachments are not imported." />
                      </p>
                    </div>
                  )}
                  {isJira && (
                    <p className="border-t pt-4 leading-6 text-muted-foreground">
                      <TranslatedText text="Select a company and entitlement for the whole file. Jira Task and Story items import as Question tickets." />
                    </p>
                  )}
                </CardContent>
              </Card>
            )}
          </div>

          <div className="flex justify-end">
            <Button type="submit" disabled={!canSubmit}>
              {submitting ? t("Importing") : t("Import")}
            </Button>
          </div>

          {summary && (
            <div className="space-y-4">
              <div className="grid gap-3 sm:grid-cols-4">
                <Metric label="Rows" value={summary.rowCount} />
                <Metric label="Created" value={summary.createdCount} />
                <Metric label="Skipped" value={summary.skippedCount} />
                <Metric label="Failed" value={summary.failedCount} />
              </div>
              <div className="overflow-x-auto rounded-md border">
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead>
                        <TranslatedText text="Row" />
                      </TableHead>
                      <TableHead>
                        <TranslatedText text="Source" />
                      </TableHead>
                      <TableHead>
                        <TranslatedText text="Result" />
                      </TableHead>
                      <TableHead>
                        <TranslatedText text="Ticket" />
                      </TableHead>
                      <TableHead>
                        <TranslatedText text="Message" />
                      </TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {summary.results.map((result) => (
                      <TableRow key={`${result.rowNumber}-${result.sourceKey}`}>
                        <TableCell>{result.rowNumber}</TableCell>
                        <TableCell>
                          {result.sourceSystem}:{result.sourceKey}
                        </TableCell>
                        <TableCell>
                          <Badge
                            variant={
                              result.result === "failed"
                                ? "destructive"
                                : "secondary"
                            }
                          >
                            {result.result}
                          </Badge>
                        </TableCell>
                        <TableCell>
                          {result.ticketId ? (
                            <SmartLink
                              href={`/support/tickets/${result.ticketId}`}
                            >
                              {result.ticketName || result.ticketId}
                            </SmartLink>
                          ) : (
                            "-"
                          )}
                        </TableCell>
                        <TableCell>{result.errorMessage || "-"}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </div>
            </div>
          )}
        </form>
      </DataState>
    </section>
  );
}

function Metric({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-md border p-4">
      <p className="text-sm text-muted-foreground">{label}</p>
      <p className="text-2xl font-semibold">{value}</p>
    </div>
  );
}
