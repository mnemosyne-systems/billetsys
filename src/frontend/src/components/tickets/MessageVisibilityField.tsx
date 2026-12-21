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
import { Switch } from "../ui/switch";

function privateAudienceLabel(role?: Role): string {
  return role === "support" || role === "tam"
    ? "Support and TAM"
    : "User and Superuser";
}

export default function MessageVisibilityField({
  role,
  checked,
  onCheckedChange,
  inline = false,
}: {
  role?: Role;
  checked: boolean;
  onCheckedChange: (checked: boolean) => void;
  inline?: boolean;
}) {
  const { t } = useTranslation();
  if (inline) {
    return (
      <div className="flex items-center justify-end gap-3">
        <span className="text-sm font-semibold text-[var(--color-section-header)]">
          {t(checked ? "Public" : "Private")}
        </span>
        <Switch
          checked={checked}
          onCheckedChange={onCheckedChange}
          aria-label={t("Message visibility: {{visibility}}", {
            visibility: t(checked ? "Public" : "Private"),
          })}
        />
      </div>
    );
  }

  return (
    <div className="flex items-center justify-between gap-4 rounded-xl border border-border px-4 py-3">
      <div className="space-y-1">
        <div className="text-sm font-semibold text-[var(--color-section-header)]">
          <TranslatedText text="Public" />{" "}
        </div>
        <p className="text-sm text-muted-foreground">
          {t(
            "On shows everyone on the ticket. Off limits the message to {{audience}}.",
            { audience: t(privateAudienceLabel(role)) },
          )}
        </p>
      </div>
      <div className="flex flex-col items-end gap-2">
        <Switch
          checked={checked}
          onCheckedChange={onCheckedChange}
          aria-label={t("Message visibility")}
        />
        <span className="text-xs font-medium text-muted-foreground">
          {t(checked ? "Public" : "Private")}
        </span>
      </div>
    </div>
  );
}
