/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import type { TFunction } from "i18next";
import { type JSX } from "react";

import { MenuOption } from "@lexical/react/LexicalTypeaheadMenuPlugin";
import { type LexicalEditor } from "lexical";

export class ComponentPickerOption extends MenuOption {
  // What shows up in the editor
  title: string;
  private localize?: (t: TFunction) => string;
  // Icon for display
  icon?: JSX.Element;
  // For extra searching.
  keywords: Array<string>;
  // TBD
  keyboardShortcut?: string;
  // What happens when you select this option?
  onSelect: (
    queryString: string,
    editor: LexicalEditor,
    showModal: (
      title: string,
      showModal: (onClose: () => void) => JSX.Element,
    ) => void,
  ) => void;

  constructor(
    title: string,
    options: {
      localize?: (t: TFunction) => string;
      icon?: JSX.Element;
      keywords?: Array<string>;
      keyboardShortcut?: string;
      onSelect: (
        queryString: string,
        editor: LexicalEditor,
        showModal: (
          title: string,
          showModal: (onClose: () => void) => JSX.Element,
        ) => void,
      ) => void;
    },
  ) {
    super(title);
    this.title = title;
    this.localize = options.localize;
    this.keywords = options.keywords || [];
    this.icon = options.icon;
    this.keyboardShortcut = options.keyboardShortcut;
    this.onSelect = options.onSelect.bind(this);
  }
  getLabel(t: TFunction): string {
    return this.localize?.(t) ?? t(this.title);
  }
}
