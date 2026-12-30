/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useTranslation } from "react-i18next";
import { TranslatedText } from "../i18n/TranslatedText";
import type { ReactNode } from "react";
import { useEffect, useMemo, useRef, useState } from "react";
import useJson from "../hooks/useJson";
import useExternalScript from "../hooks/useExternalScript";
import DataState from "../components/common/DataState";
import PageHeader from "../components/layout/PageHeader";
import { toQueryString } from "../utils/formatting";
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "../components/ui/card";
import { Button } from "../components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "../components/ui/select";
import type { NamedEntity, TicketListItem } from "../types/domain";
import type { SessionPageProps } from "../types/app";
import type {
  ReportChartPoint,
  ReportChartType,
  ReportData,
  ReportHistogramBucket,
  ReportStatPoint,
} from "../types/reports";
import { SUPPORT_TICKET_STATUSES } from "../types/tickets";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "../components/ui/table";

const REPORT_STATUS_COLORS: Partial<
  Record<(typeof SUPPORT_TICKET_STATUSES)[number], string>
> = {
  Open: "#4285f4",
  Assigned: "#fbbc04",
  Closed: "#34a853",
  Resolved: "#34a853",
  "In Progress": "#ea4335",
};

const REPORT_DEFAULT_COLORS = [
  "#4285f4",
  "#ea4335",
  "#fbbc04",
  "#34a853",
  "#9334e6",
  "#ff6d01",
  "#46bdc6",
  "#7baaf7",
  "#f07b72",
  "#fdd663",
];

interface ChartInstance {
  destroy: () => void;
  toBase64Image: () => string;
}

interface ChartConstructor {
  new (
    canvas: HTMLCanvasElement,
    config: {
      type: ReportChartType;
      data: {
        labels: string[];
        datasets: Array<{
          label?: string;
          data: number[];
          backgroundColor: string[];
          borderColor?: string;
          borderWidth: number;
          fill?: boolean;
          tension?: number;
          pointRadius?: number;
        }>;
      };
      options: Record<string, unknown>;
    },
  ): ChartInstance;
}

interface ChartWindow extends Window {
  Chart?: ChartConstructor;
}

function filenameFromDisposition(header: string | null): string | null {
  const match = header?.match(/filename="([^"]+)"/);
  return match ? match[1] : null;
}

interface ReportChartCanvasProps {
  chartKey: string;
  type: ReportChartType;
  items?: ReportChartPoint[];
  statItems?: ReportStatPoint[];
  scriptReady: boolean;
  scriptError: string;
  onChartReady?: (name: string, instance: ChartInstance | null) => void;
  colorMap?: Record<string, string>;
  integerScale?: boolean;
  fill?: boolean;
}

interface ReportChartCardProps extends ReportChartCanvasProps {
  title: string;
  children?: ReactNode;
}

function reportColorsForLabels(
  labels: string[],
  colorMap?: Record<string, string>,
) {
  return labels.map(
    (label, index) =>
      (colorMap && colorMap[label]) ||
      REPORT_DEFAULT_COLORS[index % REPORT_DEFAULT_COLORS.length],
  );
}

function ReportChartCanvas({
  chartKey,
  type,
  items,
  statItems,
  scriptReady,
  scriptError,
  onChartReady,
  colorMap,
  integerScale = false,
  fill = false,
}: ReportChartCanvasProps) {
  const { t, i18n } = useTranslation();
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const chartRef = useRef<ChartInstance | null>(null);
  const normalizedItems = useMemo(
    () => (Array.isArray(items) ? items : []),
    [items],
  );
  const normalizedStatItems = useMemo(
    () => (Array.isArray(statItems) ? statItems : []),
    [statItems],
  );
  const isStatChart = normalizedStatItems.length > 0;
  const ChartCtor = (window as ChartWindow).Chart;

  useEffect(() => {
    const hasData = isStatChart || normalizedItems.length > 0;
    if (!scriptReady || !canvasRef.current || !hasData || !ChartCtor) {
      if (chartRef.current) {
        chartRef.current.destroy();
        chartRef.current = null;
      }
      onChartReady?.(chartKey, null);
      return undefined;
    }

    if (chartRef.current) {
      chartRef.current.destroy();
    }

    const labels = isStatChart
      ? normalizedStatItems.map((item) => item.label)
      : normalizedItems.map((item) => item.label);
    const options: Record<string, unknown> = {
      locale: i18n.resolvedLanguage,
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: {
          display: type === "pie" || isStatChart,
          position: "bottom",
        },
      },
    };
    if (type !== "pie") {
      options.scales = {
        y: {
          beginAtZero: true,
          ticks: integerScale ? { stepSize: 1 } : undefined,
        },
      };
    }

    const datasets = isStatChart
      ? [
          {
            label: t("Min"),
            data: normalizedStatItems.map((item) => item.min),
            backgroundColor: labels.map(() => "#4285f4"),
            borderWidth: 0,
          },
          {
            label: t("Avg"),
            data: normalizedStatItems.map((item) => item.avg),
            backgroundColor: labels.map(() => "#fbbc04"),
            borderWidth: 0,
          },
          {
            label: t("Max"),
            data: normalizedStatItems.map((item) => item.max),
            backgroundColor: labels.map(() => "#34a853"),
            borderWidth: 0,
          },
        ]
      : [
          {
            label:
              type === "line"
                ? t("Tickets created")
                : type === "pie"
                  ? undefined
                  : t("Tickets"),
            data: normalizedItems.map((item) => item.value),
            backgroundColor: reportColorsForLabels(labels, colorMap),
            borderColor: type === "line" ? "#b00020" : undefined,
            borderWidth: type === "line" ? 2 : 0,
            fill,
            tension: type === "line" ? 0.3 : undefined,
            pointRadius: type === "line" ? 4 : undefined,
          },
        ];

    chartRef.current = new ChartCtor(canvasRef.current, {
      type,
      data: {
        labels:
          chartKey === "statusChart" ? labels.map((label) => t(label)) : labels,
        datasets,
      },
      options,
    });
    onChartReady?.(chartKey, chartRef.current);

    return () => {
      if (chartRef.current) {
        chartRef.current.destroy();
        chartRef.current = null;
      }
      onChartReady?.(chartKey, null);
    };
  }, [
    ChartCtor,
    chartKey,
    colorMap,
    fill,
    integerScale,
    i18n.resolvedLanguage,
    t,
    isStatChart,
    normalizedItems,
    normalizedStatItems,
    onChartReady,
    scriptReady,
    type,
  ]);

  if (scriptError) {
    return (
      <div className="flex h-[300px] w-full items-center justify-center text-sm text-destructive">
        <TranslatedText text="Unable to load diagrams." />
      </div>
    );
  }
  if (!scriptReady) {
    return (
      <div className="flex h-[300px] w-full items-center justify-center text-sm text-muted-foreground animate-pulse">
        <TranslatedText text="Loading diagrams..." />
      </div>
    );
  }
  if (normalizedItems.length === 0 && normalizedStatItems.length === 0) {
    return (
      <div className="flex h-[300px] w-full items-center justify-center text-sm text-muted-foreground italic">
        <TranslatedText text="No data available" />
      </div>
    );
  }
  return (
    <div className="relative w-full h-full min-h-[300px]">
      <canvas ref={canvasRef} className="absolute inset-0 h-full w-full" />
    </div>
  );
}

function ReportChartCard({
  chartKey,
  title,
  children,
  ...chartProps
}: ReportChartCardProps) {
  return (
    <Card className="flex flex-col overflow-hidden">
      <CardHeader className="flex flex-row items-center justify-between bg-muted/30 pb-4 border-b space-y-0">
        <CardTitle className="text-base font-medium">{title}</CardTitle>
        {children && (
          <div className="flex items-center space-x-2">{children}</div>
        )}
      </CardHeader>
      <CardContent className="flex-1 p-4 bg-background">
        <ReportChartCanvas chartKey={chartKey} {...chartProps} />
      </CardContent>
    </Card>
  );
}

export default function ReportsPage({ sessionState }: SessionPageProps) {
  const { t } = useTranslation();
  const session = sessionState.data;
  const role = session?.role;
  const supportsReports = ["admin", "tam", "superuser"].includes(role || "");
  const [filters, setFilters] = useState({ companyId: "", period: "all" });
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState("");
  const chartScriptState = useExternalScript(
    "/webjars/chart.js/4.6.3/dist/chart.umd.js",
  );
  const chartInstancesRef = useRef<Record<string, ChartInstance>>({});
  const reportUrl = supportsReports
    ? `/api/reports${toQueryString({ companyId: filters.companyId || undefined, period: filters.period || undefined })}`
    : null;
  const reportsState = useJson<ReportData>(reportUrl);
  const reports = reportsState.data;
  const selectedCompanyId =
    filters.companyId ||
    (reports?.selectedCompanyId ? String(reports.selectedCompanyId) : "");

  const onChartReady = (name: string, instance: ChartInstance | null) => {
    if (instance) {
      chartInstancesRef.current[name] = instance;
      return;
    }
    delete chartInstancesRef.current[name];
  };

  // Download the PDF via fetch (not a form submit): only fetch requests go
  // through AuthProvider's patched fetch, which attaches the Bearer token
  // the export endpoints require. Used for all roles; the
  // backend-provided exportPath already encodes the role-specific route.
  const exportReport = async () => {
    if (!reports?.exportPath || exporting) {
      return;
    }
    setExporting(true);
    setExportError("");
    try {
      const imageFields = {
        statusChart: chartInstancesRef.current.statusChart,
        categoryChart: chartInstancesRef.current.categoryChart,
        companyChart: chartInstancesRef.current.companyChart,
        timeChart: chartInstancesRef.current.timeChart,
        responseTimeChart: chartInstancesRef.current.responseTimeChart,
        resolutionTimeChart: chartInstancesRef.current.resolutionTimeChart,
        pickupTimeChart: chartInstancesRef.current.pickupTimeChart,
        histogramChart: chartInstancesRef.current.histogramChart,
      };
      const body = new URLSearchParams();
      Object.entries(imageFields).forEach(([name, chart]) => {
        body.set(name, chart ? chart.toBase64Image() : "");
      });
      const response = await fetch(
        `${reports.exportPath}${toQueryString({ companyId: filters.companyId || undefined, period: filters.period || undefined })}`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/x-www-form-urlencoded",
          },
          body,
        },
      );
      if (!response.ok) {
        throw new Error(
          t("Export failed with status {{status}}", {
            status: response.status,
          }),
        );
      }
      const blob = await response.blob();
      const filename =
        filenameFromDisposition(response.headers.get("Content-Disposition")) ||
        "report.pdf";
      const objectUrl = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = objectUrl;
      anchor.download = filename;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      window.setTimeout(() => URL.revokeObjectURL(objectUrl), 5000);
    } catch {
      setExportError(t("Export failed. Please try again."));
    } finally {
      setExporting(false);
    }
  };

  if (!supportsReports) {
    return (
      <section className="w-full mt-4">
        <PageHeader
          title={t("Reports")}
          subtitle={t(
            "Reports are available for admin, TAM, and superuser roles.",
          )}
        />
      </section>
    );
  }

  return (
    <section className="w-full mt-4">
      <PageHeader title={t("Reports")} />

      <DataState
        state={reportsState}
        emptyMessage={t("No report data available.")}
      >
        {reports && (
          <div className="space-y-8 pb-20">
            <div className="flex flex-col md:flex-row md:items-center justify-between space-y-4 md:space-y-0">
              {reports.showCompanyFilter ? (
                <div className="flex items-center space-x-3">
                  <span className="text-sm font-medium">
                    <TranslatedText text="Company" />
                  </span>
                  <Select
                    value={selectedCompanyId || "all"}
                    onValueChange={(value) =>
                      setFilters((current) => ({
                        ...current,
                        companyId: value === "all" ? "" : value,
                      }))
                    }
                  >
                    <SelectTrigger className="w-fit min-w-[200px]">
                      <SelectValue placeholder={t("All companies")} />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="all">
                        <TranslatedText text="All companies" />
                      </SelectItem>
                      {(reports.companies || []).map((company: NamedEntity) => (
                        <SelectItem key={company.id} value={String(company.id)}>
                          {company.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
              ) : (
                <p className="text-sm">
                  <strong className="font-medium">
                    <TranslatedText text="Company:" />
                  </strong>{" "}
                  {reports.companyName}
                </p>
              )}
              <p className="text-sm">
                <TranslatedText text="Total tickets:" />{" "}
                <strong className="font-medium text-lg">
                  {reports.totalTickets}
                </strong>
              </p>
            </div>

            <div className="grid gap-6 md:grid-cols-2 lg:grid-cols-2">
              <ReportChartCard
                chartKey="statusChart"
                title={t("Tickets by Status")}
                type="pie"
                items={reports.status}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                colorMap={REPORT_STATUS_COLORS}
                onChartReady={onChartReady}
              />
              <ReportChartCard
                chartKey="categoryChart"
                title={t("Tickets by Category")}
                type="bar"
                items={reports.category}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                integerScale
                onChartReady={onChartReady}
              />
              {reports.showCompanyChart && (
                <ReportChartCard
                  chartKey="companyChart"
                  title={t("Tickets by Company")}
                  type="bar"
                  items={reports.company}
                  scriptReady={chartScriptState.loaded}
                  scriptError={chartScriptState.error}
                  integerScale
                  onChartReady={onChartReady}
                />
              )}
              <ReportChartCard
                chartKey="timeChart"
                title={t("Ticket Volume Over Time")}
                type="line"
                items={reports.timeline}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                integerScale
                fill
                onChartReady={onChartReady}
              >
                <div className="flex items-center space-x-2 text-sm font-normal">
                  <span className="text-muted-foreground">
                    <TranslatedText text="Period" />
                  </span>
                  <Select
                    value={filters.period || "all"}
                    onValueChange={(value) =>
                      setFilters((current) => ({
                        ...current,
                        period: value,
                      }))
                    }
                  >
                    <SelectTrigger className="h-8 min-w-[100px]">
                      <SelectValue placeholder={t("Period")} />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="all">
                        <TranslatedText text="All" />
                      </SelectItem>
                      <SelectItem value="year">
                        <TranslatedText text="Year" />
                      </SelectItem>
                      <SelectItem value="month">
                        <TranslatedText text="Month" />
                      </SelectItem>
                    </SelectContent>
                  </Select>
                </div>
              </ReportChartCard>
              <ReportChartCard
                chartKey="responseTimeChart"
                title={t("First Response Time (hours)")}
                type="bar"
                statItems={reports.firstResponse}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                onChartReady={onChartReady}
              />
              <ReportChartCard
                chartKey="pickupTimeChart"
                title={t("Pickup Time (hours)")}
                type="bar"
                statItems={reports.pickupTime}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                onChartReady={onChartReady}
              />
              <ReportChartCard
                chartKey="resolutionTimeChart"
                title={t("Resolution Time (hours)")}
                type="bar"
                statItems={reports.resolutionTime}
                scriptReady={chartScriptState.loaded}
                scriptError={chartScriptState.error}
                onChartReady={onChartReady}
              />
            </div>

            <Card className="overflow-hidden">
              <CardHeader className="bg-muted/30 pb-4 border-b">
                <CardTitle className="text-base font-medium">
                  <TranslatedText text="Resolution Time" />
                </CardTitle>
              </CardHeader>
              <CardContent className="p-4 grid gap-8 lg:grid-cols-2">
                <div>
                  <ReportChartCanvas
                    chartKey="histogramChart"
                    type="bar"
                    items={(reports.histogram || []).map(
                      (bucket: ReportHistogramBucket) => ({
                        label: bucket.label,
                        value: bucket.count,
                      }),
                    )}
                    scriptReady={chartScriptState.loaded}
                    scriptError={chartScriptState.error}
                    integerScale
                    onChartReady={onChartReady}
                  />
                </div>
                <div className="overflow-x-auto">
                  <Table className="text-sm">
                    <TableHeader>
                      <TableRow className="bg-muted/50 hover:bg-muted/50">
                        <TableHead>
                          <TranslatedText text="Duration" />
                        </TableHead>
                        <TableHead className="text-right">
                          <TranslatedText text="Count" />
                        </TableHead>
                        <TableHead>
                          <TranslatedText text="Tickets" />
                        </TableHead>
                      </TableRow>
                    </TableHeader>
                    <TableBody>
                      {(reports.histogram || []).map(
                        (bucket: ReportHistogramBucket) => (
                          <TableRow key={bucket.label}>
                            <TableCell className="whitespace-nowrap">
                              {bucket.label}
                            </TableCell>
                            <TableCell className="text-right">
                              {bucket.count}
                            </TableCell>
                            <TableCell>
                              {bucket.tickets.length === 0
                                ? "—"
                                : bucket.tickets.map(
                                    (ticket: TicketListItem, index: number) => (
                                      <span key={ticket.id}>
                                        <a
                                          className="text-primary hover:underline hover:text-primary/80"
                                          href={`/tickets/${ticket.id}`}
                                        >
                                          {ticket.name}
                                        </a>
                                        {index < bucket.tickets.length - 1
                                          ? ", "
                                          : ""}
                                      </span>
                                    ),
                                  )}
                            </TableCell>
                          </TableRow>
                        ),
                      )}
                    </TableBody>
                  </Table>
                </div>
              </CardContent>
            </Card>

            <div className="flex items-center justify-end space-x-3 pt-4">
              {exportError && (
                <p className="text-destructive text-sm">{exportError}</p>
              )}
              <Button
                variant="outline"
                onClick={exportReport}
                disabled={!chartScriptState.loaded || exporting}
              >
                {exporting ? t("Exporting…") : t("Export")}
              </Button>
            </div>
          </div>
        )}
      </DataState>
    </section>
  );
}
