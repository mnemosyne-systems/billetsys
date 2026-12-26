/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { useState } from "react";
import { toast } from "sonner";
import useJson from "../../hooks/useJson";
import type { Id } from "../../types/app";
import { postForm } from "../../utils/api";
import { toQueryString } from "../../utils/formatting";
import { Button } from "../ui/button";
import { Field, FieldLabel } from "../ui/field";
import { Input } from "../ui/input";

interface TicketEscalation {
  tier: number;
  engineeringNotified: boolean;
  canEscalate: boolean;
  canDeescalate: boolean;
}

interface TicketEscalationFieldProps {
  ticketId: Id;
  refreshKey: number;
  onChange: () => void;
}

export default function TicketEscalationField({
  ticketId,
  refreshKey,
  onChange,
}: TicketEscalationFieldProps) {
  const url = `/api/ticket-escalations/${ticketId}`;
  const { data } = useJson<TicketEscalation>(
    `${url}${toQueryString({ refresh: refreshKey })}`,
    { keepPreviousData: true },
  );
  const [saving, setSaving] = useState(false);

  const change = async (action: "escalate" | "deescalate") => {
    if (!data || saving) {
      return;
    }
    setSaving(true);
    try {
      const response = await postForm(`${url}/${action}`, [
        ["tier", data.tier],
      ]);
      const updated = (await response.json()) as TicketEscalation;
      toast.success(
        updated.engineeringNotified
          ? "Engineering notified."
          : `Ticket moved to tier ${updated.tier}.`,
      );
    } catch (error: unknown) {
      toast.error(
        error instanceof Error ? error.message : "Unable to change the tier.",
      );
    } finally {
      setSaving(false);
      onChange();
    }
  };

  return (
    <Field>
      <FieldLabel>Support tier</FieldLabel>
      <div className="flex items-center gap-2">
        <Input
          value={
            data
              ? `${data.tier}${data.engineeringNotified ? " (Engineering notified)" : ""}`
              : "-"
          }
          readOnly
          aria-label="Support tier"
        />
        {data?.canDeescalate && (
          <Button
            type="button"
            variant="outline"
            disabled={saving}
            onClick={() => change("deescalate")}
          >
            De-escalate
          </Button>
        )}
        {data?.canEscalate && (
          <Button
            type="button"
            variant="outline"
            disabled={saving}
            onClick={() => change("escalate")}
          >
            Escalate
          </Button>
        )}
      </div>
    </Field>
  );
}
