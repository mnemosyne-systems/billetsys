/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import assert from "node:assert/strict";
import test from "node:test";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { createServer } from "vite";

const server = await createServer({
  server: { middlewareMode: true, watch: null, hmr: false },
  optimizeDeps: { noDiscovery: true, include: [] },
  appType: "custom",
});
let MarkdownContent;
try {
  ({ default: MarkdownContent } = await server.ssrLoadModule(
    "/src/components/markdown/MarkdownContent.tsx",
  ));
} finally {
  await server.close();
}

// Tags are reduced to their names so the assertions do not depend on styling.
function render(markdown) {
  return renderToStaticMarkup(
    createElement(MarkdownContent, null, markdown),
  ).replace(/<(\w+)[^>]*>/g, "<$1>");
}

test("asterisks inside code are shown exactly as written", () => {
  const command = "rm *.log *.txt";
  for (const markdown of [
    `Run \`${command}\` first`,
    `Use * as a wildcard: \`${command}\``,
    `\`\`\`\n${command}\n\`\`\``,
    `~~~\n${command}\n~~~`,
    `\`\`\`\n${command}`,
    `- \`\`\`\n  ${command}\n  \`\`\``,
  ]) {
    const html = render(markdown);
    assert.ok(html.includes(command), `${markdown}\n${html}`);
  }
});

test("list items that start with * keep their bullet and bold text", () => {
  const html = render(
    "* `Ctrl+A` opens **Active tickets**\n* Sent to *all* users",
  );
  assert.equal(html.match(/<li>/g)?.length, 2, html);
  assert.ok(html.includes("<strong>Active tickets</strong>"), html);
  assert.ok(html.includes("<em>all</em>"), html);
});

test("spaces inside emphasis are still corrected", () => {
  const html = render("A ** bold ** and * italic * word, ** run `ls` **");
  assert.ok(html.includes("<strong>bold</strong>"), html);
  assert.ok(html.includes("<em>italic</em>"), html);
  assert.ok(html.includes("<strong>run <code>ls</code></strong>"), html);
});

test("a fence marker inside a sentence does not stop the correction", () => {
  for (const marker of ["```", "~~~"]) {
    for (const start of [`Use ${marker} for code`, "```ls``` lists files"]) {
      const html = render(`${start}. Then ** bold ** here\n\nAnd ** more **`);
      assert.ok(html.includes("<strong>bold</strong>"), html);
      assert.ok(html.includes("<strong>more</strong>"), html);
    }
  }
});
