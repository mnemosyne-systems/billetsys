/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import { TranslatedText } from "../../i18n/TranslatedText";
import { useTranslation } from "react-i18next";
import { type JSX, useMemo, useState } from "react";

import { INSERT_TABLE_COMMAND } from "@lexical/table";
import { type LexicalEditor } from "lexical";

import { Button } from "@/components/ui/button";
import { DialogFooter } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export function InsertTableDialog({
  activeEditor,
  onClose,
}: {
  activeEditor: LexicalEditor;
  onClose: () => void;
}): JSX.Element {
  const { t } = useTranslation();
  const [rows, setRows] = useState("5");
  const [columns, setColumns] = useState("5");
  const isDisabled = useMemo(() => {
    const row = Number(rows);
    const column = Number(columns);
    return !(
      row &&
      row > 0 &&
      row <= 500 &&
      column &&
      column > 0 &&
      column <= 50
    );
  }, [rows, columns]);

  const onClick = () => {
    activeEditor.dispatchCommand(INSERT_TABLE_COMMAND, {
      columns,
      rows,
    });

    onClose();
  };

  return (
    <>
      <div className="grid gap-2">
        <Label htmlFor="table-modal-rows">
          {" "}
          <TranslatedText text="Rows" />{" "}
        </Label>
        <Input
          id="table-modal-rows"
          placeholder={t("# of rows (1-500)")}
          onChange={(e) => setRows(e.target.value)}
          value={rows}
          data-test-id="table-modal-rows"
          type="number"
        />
      </div>
      <div className="grid gap-2">
        <Label htmlFor="table-modal-columns">
          {" "}
          <TranslatedText text="Columns" />{" "}
        </Label>
        <Input
          id="table-modal-columns"
          placeholder={t("# of columns (1-50)")}
          onChange={(e) => setColumns(e.target.value)}
          value={columns}
          data-test-id="table-modal-columns"
          type="number"
        />
      </div>
      <DialogFooter data-test-id="table-model-confirm-insert">
        <Button disabled={isDisabled} onClick={onClick}>
          <TranslatedText text="Confirm" />{" "}
        </Button>
      </DialogFooter>
    </>
  );
}
