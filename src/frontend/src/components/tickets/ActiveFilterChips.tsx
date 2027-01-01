/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { XIcon } from "lucide-react";
import { useTranslation } from "react-i18next";
import { TranslatedText } from "../../i18n/TranslatedText";
import type { AdvancedSearchChip } from "../../utils/advancedSearch";
import { Badge } from "../ui/badge";

interface ActiveFilterChipsProps {
  chips: AdvancedSearchChip[];
  onRemoveChip: (chipId: string) => void;
}

export default function ActiveFilterChips({
  chips,
  onRemoveChip,
}: ActiveFilterChipsProps) {
  const { t } = useTranslation();
  return (
    <div className="flex flex-wrap items-center gap-2">
      <span className="text-xs font-medium text-muted-foreground">
        <TranslatedText text="Active filters:" />{" "}
      </span>
      {chips.map((chip) => (
        <Badge
          key={chip.id}
          variant="secondary"
          className="max-w-full gap-1 pr-1"
        >
          <span className="truncate">{chip.label}</span>
          <button
            type="button"
            className="ml-0.5 rounded-full p-0.5 hover:bg-foreground/10 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            aria-label={t("Remove {{filter}}", { filter: chip.label })}
            onClick={() => onRemoveChip(chip.id)}
          >
            <XIcon className="size-3" aria-hidden="true" />
          </button>
        </Badge>
      ))}
    </div>
  );
}
