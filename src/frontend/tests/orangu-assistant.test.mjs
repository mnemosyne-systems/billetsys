/*
 * Eclipse Public License - v 2.0
 *
 *   THE ACCOMPANYING PROGRAM IS PROVIDED UNDER THE TERMS OF THIS ECLIPSE
 *   PUBLIC LICENSE ("AGREEMENT"). ANY USE, REPRODUCTION OR DISTRIBUTION
 *   OF THE PROGRAM CONSTITUTES RECIPIENT'S ACCEPTANCE OF THIS AGREEMENT.
 */

import assert from "node:assert/strict";
import test from "node:test";
import { StrictMode, act, createElement as h, useEffect } from "react";
import { createServer } from "vite";

function installDomEnvironment() {
  let doc = null;
  let win = null;
  class MiniEvent {
    constructor(type, init = {}) {
      this.type = type;
      this.bubbles = Boolean(init.bubbles);
      this.cancelable = Boolean(init.cancelable);
      this.key = init.key || "";
      this.defaultPrevented = false;
      this.propagationStopped = false;
      this.immediateStopped = false;
      this.target = null;
      this.currentTarget = null;
      this.eventPhase = 0;
    }
    preventDefault() {
      if (this.cancelable) this.defaultPrevented = true;
    }
    stopPropagation() {
      this.propagationStopped = true;
    }
    stopImmediatePropagation() {
      this.immediateStopped = true;
      this.propagationStopped = true;
    }
  }

  class MiniEventTarget {
    constructor() {
      this._listeners = new Map();
    }
    addEventListener(type, listener) {
      if (typeof listener !== "function") return;
      let set = this._listeners.get(type);
      if (!set) {
        set = new Set();
        this._listeners.set(type, set);
      }
      set.add(listener);
    }
    removeEventListener(type, listener) {
      this._listeners.get(type)?.delete(listener);
    }
    _invokeListeners(type, event) {
      const set = this._listeners.get(type);
      if (!set) return;
      for (const listener of [...set]) {
        if (event.immediateStopped) break;
        listener.call(this, event);
      }
    }
    dispatchEvent(event) {
      event.target = this;
      const chain = [];
      const addAncestors = (start) => {
        for (let cur = start; cur; cur = cur.parentNode || null) {
          chain.push(cur);
        }
      };
      addAncestors(this);
      chain.push(doc);
      chain.push(win);
      event.eventPhase = 3;
      for (const node of chain) {
        if (event.propagationStopped) break;
        event.currentTarget = node;
        node._invokeListeners?.(event.type, event);
        if (!event.bubbles && node === this) break;
      }
      event.currentTarget = null;
      event.eventPhase = 0;
      return !event.defaultPrevented;
    }
  }

  class MiniNode extends MiniEventTarget {
    constructor(nodeType, nodeName) {
      super();
      this.nodeType = nodeType;
      this.nodeName = nodeName;
      this.parentNode = null;
      this.childNodes = [];
      this.ownerDocument = doc;
    }
    get firstChild() {
      return this.childNodes[0] || null;
    }
    get lastChild() {
      return this.childNodes[this.childNodes.length - 1] || null;
    }
    get previousSibling() {
      if (!this.parentNode) return null;
      const idx = this.parentNode.childNodes.indexOf(this);
      return idx > 0 ? this.parentNode.childNodes[idx - 1] : null;
    }
    get nextSibling() {
      if (!this.parentNode) return null;
      const idx = this.parentNode.childNodes.indexOf(this);
      return idx >= 0 && idx + 1 < this.parentNode.childNodes.length
        ? this.parentNode.childNodes[idx + 1]
        : null;
    }
    get isConnected() {
      return this === doc || this === doc.documentElement
        ? true
        : Boolean(this.parentNode?.isConnected);
    }
    getRootNode() {
      return this.parentNode ? this.parentNode.getRootNode() : this;
    }
    contains(other) {
      for (let cur = other; cur; cur = cur.parentNode) {
        if (cur === this) return true;
      }
      return false;
    }
    appendChild(child) {
      return this.insertBefore(child, null);
    }
    insertBefore(child, ref) {
      if (child.nodeType === 11) {
        for (const grand of [...child.childNodes]) {
          this.insertBefore(grand, ref);
        }
        return child;
      }
      if (child.parentNode) {
        child.parentNode.removeChild(child);
      }
      child.parentNode = this;
      if (ref) {
        const idx = this.childNodes.indexOf(ref);
        if (idx >= 0) {
          this.childNodes.splice(idx, 0, child);
          return child;
        }
      }
      this.childNodes.push(child);
      return child;
    }
    removeChild(child) {
      const idx = this.childNodes.indexOf(child);
      if (idx >= 0) {
        this.childNodes.splice(idx, 1);
        child.parentNode = null;
      }
      return child;
    }
    get textContent() {
      return this.childNodes.map((child) => child.textContent).join("");
    }
    set textContent(value) {
      for (const child of [...this.childNodes]) {
        child.parentNode = null;
      }
      this.childNodes = [];
      if (value !== "" && value !== null && value !== undefined) {
        this.appendChild(doc.createTextNode(String(value)));
      }
    }
  }

  class MiniText extends MiniNode {
    constructor(nodeType, nodeName, data) {
      super(nodeType, nodeName);
      this._data = String(data ?? "");
    }
    get nodeValue() {
      return this._data;
    }
    set nodeValue(val) {
      this._data = String(val ?? "");
    }
    get data() {
      return this._data;
    }
    set data(val) {
      this._data = String(val ?? "");
    }
    get textContent() {
      return this._data;
    }
    set textContent(val) {
      this._data = String(val ?? "");
    }
  }

  class MiniElement extends MiniNode {
    constructor(tagName, namespaceURI = "http://www.w3.org/1999/xhtml") {
      super(1, tagName.toUpperCase());
      this.tagName = this.nodeName;
      this.namespaceURI = namespaceURI;
      this._attrs = new Map();
      this.style = {
        setProperty() {},
        removeProperty() {},
        getPropertyValue() {
          return "";
        },
      };
      this.classList = {
        add() {},
        remove() {},
        contains() {
          return false;
        },
      };
    }
    setAttribute(name, value) {
      this._attrs.set(String(name).toLowerCase(), String(value));
    }
    setAttributeNS(_ns, name, value) {
      this.setAttribute(name, value);
    }
    getAttribute(name) {
      return this._attrs.get(String(name).toLowerCase()) ?? null;
    }
    hasAttribute(name) {
      return this._attrs.has(String(name).toLowerCase());
    }
    removeAttribute(name) {
      this._attrs.delete(String(name).toLowerCase());
    }
    get id() {
      return this.getAttribute("id") || "";
    }
    set id(val) {
      this.setAttribute("id", val);
    }
    get className() {
      return this.getAttribute("class") || "";
    }
    set className(val) {
      this.setAttribute("class", val);
    }
    get disabled() {
      return this.hasAttribute("disabled");
    }
    set disabled(val) {
      if (val) this.setAttribute("disabled", "");
      else this.removeAttribute("disabled");
    }
    get scrollHeight() {
      return 0;
    }
    get scrollTop() {
      return this._scrollTop || 0;
    }
    set scrollTop(val) {
      this._scrollTop = val;
    }
    focus() {}
    click() {
      this.dispatchEvent(
        new MiniEvent("click", { bubbles: true, cancelable: true }),
      );
    }
    querySelectorAll(selector) {
      const results = [];
      const tag = selector.toLowerCase();
      const visit = (node) => {
        for (const child of node.childNodes) {
          if (child.nodeType === 1) {
            if (child.tagName.toLowerCase() === tag) results.push(child);
            visit(child);
          }
        }
      };
      visit(this);
      return results;
    }
    querySelector(selector) {
      return this.querySelectorAll(selector)[0] || null;
    }
  }

  class MiniHTMLElement extends MiniElement {}

  class MiniHTMLInputElement extends MiniHTMLElement {
    constructor(tagName) {
      super(tagName);
      this._value = "";
      this._checked = false;
    }
    get type() {
      return this.getAttribute("type") || "text";
    }
    set type(val) {
      this.setAttribute("type", val);
    }
    get value() {
      return this._value;
    }
    set value(val) {
      this._value = String(val ?? "");
    }
    get checked() {
      return this._checked;
    }
    set checked(val) {
      this._checked = Boolean(val);
    }
    click() {
      if (this.type === "checkbox") {
        const desc = Object.getOwnPropertyDescriptor(
          MiniHTMLInputElement.prototype,
          "checked",
        );
        const current = desc.get.call(this);
        desc.set.call(this, !current);
      }
      return super.click();
    }
  }

  class MiniHTMLTextAreaElement extends MiniHTMLElement {
    constructor(tagName) {
      super(tagName);
      this._value = "";
    }
    get value() {
      return this._value;
    }
    set value(val) {
      this._value = String(val ?? "");
    }
  }

  class MiniHTMLFormElement extends MiniHTMLElement {}
  class MiniHTMLIFrameElement extends MiniHTMLElement {}

  doc = new MiniNode(9, "#document");
  doc.ownerDocument = doc;
  win = new MiniEventTarget();
  doc.defaultView = win;
  doc.createElement = (tag) => {
    const lower = String(tag).toLowerCase();
    if (lower === "input") return new MiniHTMLInputElement(lower);
    if (lower === "textarea") return new MiniHTMLTextAreaElement(lower);
    if (lower === "form") return new MiniHTMLFormElement(lower);
    if (lower === "iframe") return new MiniHTMLIFrameElement(lower);
    return new MiniHTMLElement(lower);
  };
  doc.createElementNS = (ns, tag) => new MiniElement(tag, ns);
  doc.createTextNode = (text) => new MiniText(3, "#text", text);
  doc.createComment = (text) => new MiniText(8, "#comment", text);
  doc.createDocumentFragment = () => new MiniNode(11, "#document-fragment");
  doc.documentElement = doc.createElement("html");
  doc.body = doc.createElement("body");
  doc.documentElement.appendChild(doc.body);
  doc.appendChild(doc.documentElement);
  doc.activeElement = doc.body;

  doc.oninput = null;
  doc.onchange = null;
  win.document = doc;
  win.HTMLInputElement = MiniHTMLInputElement;
  win.HTMLTextAreaElement = MiniHTMLTextAreaElement;
  win.HTMLFormElement = MiniHTMLFormElement;
  win.HTMLIFrameElement = MiniHTMLIFrameElement;
  win.HTMLElement = MiniHTMLElement;
  win.Element = MiniElement;
  win.Node = MiniNode;
  win.Text = MiniText;
  win.Event = MiniEvent;

  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  globalThis.window = win;
  globalThis.document = doc;
  globalThis.HTMLElement = MiniHTMLElement;
  globalThis.HTMLInputElement = MiniHTMLInputElement;
  globalThis.HTMLTextAreaElement = MiniHTMLTextAreaElement;
  globalThis.HTMLFormElement = MiniHTMLFormElement;
  globalThis.HTMLIFrameElement = MiniHTMLIFrameElement;
  globalThis.Element = MiniElement;
  globalThis.Node = MiniNode;
  globalThis.Text = MiniText;
  globalThis.Event = MiniEvent;

  return { doc, MiniEvent };
}

const dom = installDomEnvironment();
const { createRoot } = await import("react-dom/client");
const { MemoryRouter, Routes, Route, useNavigate } =
  await import("react-router-dom");

const server = await createServer({
  server: { middlewareMode: true, watch: null, hmr: false },
  optimizeDeps: { noDiscovery: true, include: [] },
  appType: "custom",
});

let OranguAssistantProvider;
let OranguAssistantTrigger;
let OranguAssistantWindow;
let useOranguTicketContext;
let oranguContextKey;
let createInitialOranguWindowState;
let resetOranguWindowState;
let beginOranguSubmit;
let applyOranguReply;
let applyOranguError;
let postJson;
try {
  ({
    OranguAssistantProvider,
    OranguAssistantTrigger,
    OranguAssistantWindow,
    useOranguTicketContext,
    oranguContextKey,
    createInitialOranguWindowState,
    resetOranguWindowState,
    beginOranguSubmit,
    applyOranguReply,
    applyOranguError,
  } = await server.ssrLoadModule("/src/components/common/OranguAssistant.tsx"));
  ({ postJson } = await server.ssrLoadModule("/src/utils/api.ts"));
} finally {
  await server.close();
}

function setReactInputValue(element, value) {
  const proto =
    element.tagName === "TEXTAREA"
      ? globalThis.HTMLTextAreaElement.prototype
      : globalThis.HTMLInputElement.prototype;
  const setter = Object.getOwnPropertyDescriptor(proto, "value").set;
  setter.call(element, value);
  element.dispatchEvent(new dom.MiniEvent("input", { bubbles: true }));
}

function findButton(container, label) {
  return container
    .querySelectorAll("button")
    .find((btn) => btn.textContent.trim() === label);
}

test("first chat request in StrictMode completes instead of getting stuck on Thinking…", async () => {
  const originalFetch = globalThis.fetch;
  const chatRequests = [];
  globalThis.fetch = async (url, init) => {
    if (String(url) === "/api/orangu") {
      return new globalThis.Response(JSON.stringify({ enabled: true }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (String(url) === "/api/orangu/chat") {
      chatRequests.push(JSON.parse(String(init.body)));
      return new globalThis.Response(
        JSON.stringify({ reply: "First reply arrived" }),
        { status: 200, headers: { "Content-Type": "application/json" } },
      );
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  const container = dom.doc.createElement("div");
  dom.doc.body.appendChild(container);
  const root = createRoot(container);

  try {
    await act(async () => {
      root.render(
        h(
          StrictMode,
          null,
          h(
            MemoryRouter,
            { initialEntries: ["/"] },
            h(
              OranguAssistantProvider,
              null,
              h(OranguAssistantTrigger, null),
              h(OranguAssistantWindow, null),
            ),
          ),
        ),
      );
    });

    const trigger = findButton(container, "Ask orangu");
    assert.ok(trigger);
    await act(async () => {
      trigger.click();
    });

    const textarea = container.querySelector("textarea");
    assert.ok(textarea);
    await act(async () => {
      setReactInputValue(textarea, "Hello orangu");
    });

    const sendButton = findButton(container, "Send");
    assert.ok(sendButton);
    assert.equal(sendButton.disabled, false);

    await act(async () => {
      container
        .querySelector("form")
        .dispatchEvent(
          new dom.MiniEvent("submit", { bubbles: true, cancelable: true }),
        );
    });

    assert.equal(chatRequests.length, 1);
    assert.equal(chatRequests[0].prompt, "Hello orangu");
    assert.ok(container.textContent.includes("First reply arrived"));
    assert.ok(findButton(container, "Send"));
    assert.equal(findButton(container, "Thinking…"), undefined);
  } finally {
    await act(async () => {
      root.unmount();
    });
    container.parentNode?.removeChild(container);
    globalThis.fetch = originalFetch;
  }
});

test("unchecking Include ticket context persists when ticket title updates on the same ticket and resets on ticket change", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    if (String(url) === "/api/orangu") {
      return new globalThis.Response(JSON.stringify({ enabled: true }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  let navigateFn;
  function TicketPageHarness({ title }) {
    useOranguTicketContext(42, "SUP-00042", title);
    const nav = useNavigate();
    useEffect(() => {
      navigateFn = nav;
    }, [nav]);
    return h(OranguAssistantTrigger, { ticketPage: true });
  }

  function OtherTicketHarness() {
    useOranguTicketContext(99, "SUP-00099", "Other ticket");
    return h(OranguAssistantTrigger, { ticketPage: true });
  }

  const container = dom.doc.createElement("div");
  dom.doc.body.appendChild(container);
  const root = createRoot(container);

  function renderTree(title) {
    return h(
      StrictMode,
      null,
      h(
        MemoryRouter,
        { initialEntries: ["/support/tickets/42"] },
        h(
          OranguAssistantProvider,
          null,
          h(
            Routes,
            null,
            h(Route, {
              path: "/support/tickets/42",
              element: h(TicketPageHarness, { title }),
            }),
            h(Route, {
              path: "/support/tickets/99",
              element: h(OtherTicketHarness, null),
            }),
          ),
          h(OranguAssistantWindow, null),
        ),
      ),
    );
  }

  try {
    await act(async () => {
      root.render(renderTree("Original ticket title"));
    });

    const trigger = findButton(container, "Ask about this ticket");
    assert.ok(trigger);
    await act(async () => {
      trigger.click();
    });

    const checkbox = container.querySelector("input");
    assert.ok(checkbox);
    assert.equal(checkbox.checked, true);

    await act(async () => {
      checkbox.click();
    });
    assert.equal(container.querySelector("input").checked, false);

    // Updating the ticket title keeps Include ticket context unchecked because the ticket ID stayed 42.
    await act(async () => {
      root.render(renderTree("Edited ticket title"));
    });
    assert.equal(container.querySelector("input").checked, false);

    // Navigating to another ticket resets Include ticket context to checked.
    await act(async () => {
      navigateFn("/support/tickets/99");
    });
    assert.equal(container.querySelector("input").checked, true);
  } finally {
    await act(async () => {
      root.unmount();
    });
    container.parentNode?.removeChild(container);
    globalThis.fetch = originalFetch;
  }
});

test("unchecking Include ticket context persists across query parameter changes on the same ticket and resets when leaving the ticket", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    if (String(url) === "/api/orangu") {
      return new globalThis.Response(JSON.stringify({ enabled: true }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  let navigateFn;
  function TicketPageHarness() {
    useOranguTicketContext(42, "SUP-00042", "Ticket 42");
    const nav = useNavigate();
    useEffect(() => {
      navigateFn = nav;
    }, [nav]);
    return h(OranguAssistantTrigger, { ticketPage: true });
  }

  function TicketListHarness() {
    const nav = useNavigate();
    useEffect(() => {
      navigateFn = nav;
    }, [nav]);
    return h(OranguAssistantTrigger, null);
  }

  const container = dom.doc.createElement("div");
  dom.doc.body.appendChild(container);
  const root = createRoot(container);

  try {
    await act(async () => {
      root.render(
        h(
          StrictMode,
          null,
          h(
            MemoryRouter,
            { initialEntries: ["/support/tickets/42"] },
            h(
              OranguAssistantProvider,
              null,
              h(
                Routes,
                null,
                h(Route, {
                  path: "/support/tickets",
                  element: h(TicketListHarness, null),
                }),
                h(Route, {
                  path: "/support/tickets/42",
                  element: h(TicketPageHarness, null),
                }),
              ),
              h(OranguAssistantWindow, null),
            ),
          ),
        ),
      );
    });

    const trigger = findButton(container, "Ask about this ticket");
    assert.ok(trigger);
    await act(async () => {
      trigger.click();
    });

    const checkbox = container.querySelector("input");
    assert.ok(checkbox);
    assert.equal(checkbox.checked, true);

    await act(async () => {
      checkbox.click();
    });
    assert.equal(container.querySelector("input").checked, false);

    // Navigating with query parameters on the same ticket preserves the unchecked preference.
    await act(async () => {
      navigateFn("/support/tickets/42?replyAdded=1");
    });
    assert.equal(container.querySelector("input").checked, false);

    // Leaving the ticket and returning resets Include ticket context to checked.
    await act(async () => {
      navigateFn("/support/tickets");
    });
    assert.equal(container.querySelector("input"), null);

    await act(async () => {
      navigateFn("/support/tickets/42");
    });
    assert.equal(container.querySelector("input").checked, true);
  } finally {
    await act(async () => {
      root.unmount();
    });
    container.parentNode?.removeChild(container);
    globalThis.fetch = originalFetch;
  }
});

test("component resets conversation, draft, and ignores late replies across ticket navigation", async () => {
  const originalFetch = globalThis.fetch;
  let resolveDeferred;
  const chatCalls = [];
  globalThis.fetch = async (url, init) => {
    if (String(url) === "/api/orangu") {
      return new globalThis.Response(JSON.stringify({ enabled: true }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    if (String(url) === "/api/orangu/chat") {
      chatCalls.push({
        body: JSON.parse(String(init.body)),
        signal: init.signal,
      });
      if (chatCalls.length === 1) {
        return new globalThis.Response(
          JSON.stringify({ reply: "Ticket 10 reply" }),
          { status: 200, headers: { "Content-Type": "application/json" } },
        );
      }
      return await new Promise((resolve) => {
        resolveDeferred = resolve;
      });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  let navigateFn;
  function TicketHarness({ id, name }) {
    useOranguTicketContext(id, name, `Title ${id}`);
    const nav = useNavigate();
    useEffect(() => {
      navigateFn = nav;
    }, [nav]);
    return h(OranguAssistantTrigger, { ticketPage: true });
  }

  const container = dom.doc.createElement("div");
  dom.doc.body.appendChild(container);
  const root = createRoot(container);

  try {
    await act(async () => {
      root.render(
        h(
          StrictMode,
          null,
          h(
            MemoryRouter,
            { initialEntries: ["/support/tickets/10"] },
            h(
              OranguAssistantProvider,
              null,
              h(
                Routes,
                null,
                h(Route, {
                  path: "/support/tickets/10",
                  element: h(TicketHarness, { id: 10, name: "SUP-00010" }),
                }),
                h(Route, {
                  path: "/support/tickets/20",
                  element: h(TicketHarness, { id: 20, name: "SUP-00020" }),
                }),
              ),
              h(OranguAssistantWindow, null),
            ),
          ),
        ),
      );
    });

    await act(async () => {
      findButton(container, "Ask about this ticket").click();
    });
    await act(async () => {
      setReactInputValue(container.querySelector("textarea"), "First prompt");
    });
    await act(async () => {
      container
        .querySelector("form")
        .dispatchEvent(
          new dom.MiniEvent("submit", { bubbles: true, cancelable: true }),
        );
    });
    assert.ok(container.textContent.includes("Ticket 10 reply"));

    // Start a second request on ticket 10, then switch to ticket 20 before it completes.
    await act(async () => {
      setReactInputValue(
        container.querySelector("textarea"),
        "In flight draft",
      );
    });
    await act(async () => {
      container
        .querySelector("form")
        .dispatchEvent(
          new dom.MiniEvent("submit", { bubbles: true, cancelable: true }),
        );
    });
    assert.equal(chatCalls.length, 2);

    await act(async () => {
      navigateFn("/support/tickets/20");
    });
    assert.equal(chatCalls[1].signal.aborted, true);
    assert.equal(container.querySelector("textarea").value, "");
    assert.equal(container.textContent.includes("Ticket 10 reply"), false);

    // Late resolution of ticket 10 request must not leak into ticket 20.
    await act(async () => {
      resolveDeferred(
        new globalThis.Response(JSON.stringify({ reply: "Stale reply" }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      );
    });
    assert.equal(container.textContent.includes("Stale reply"), false);

    // Returning to ticket 10 starts with a clean slate.
    await act(async () => {
      navigateFn("/support/tickets/10");
    });
    assert.equal(container.textContent.includes("Ticket 10 reply"), false);
    assert.equal(container.querySelector("textarea").value, "");
  } finally {
    await act(async () => {
      root.unmount();
    });
    container.parentNode?.removeChild(container);
    globalThis.fetch = originalFetch;
  }
});

test("toggling includeTicket off clears ticket conversation history and error", () => {
  const withContextKey = oranguContextKey(42, true);
  let state = createInitialOranguWindowState(withContextKey);
  state = { ...state, prompt: "Summarize?" };
  const submitEpoch = state.requestEpoch;
  state = beginOranguSubmit(state, withContextKey);
  state = applyOranguReply(
    state,
    submitEpoch,
    "Summarize?",
    "Secret ticket summary",
  );
  assert.equal(state.history.length, 2);

  const withoutContextKey = oranguContextKey(42, false);
  assert.notEqual(withoutContextKey, withContextKey);
  const reset = resetOranguWindowState(state, withoutContextKey);
  assert.deepEqual(reset.history, []);
  assert.equal(reset.prompt, "");
  assert.equal(reset.error, "");
  assert.equal(reset.pending, false);
  assert.equal(reset.requestEpoch, submitEpoch + 1);
});

test("switching tickets resets draft and conversation and does not restore prior ticket history on return", () => {
  let state = createInitialOranguWindowState(oranguContextKey(10, true));
  state = applyOranguReply(
    beginOranguSubmit(state, oranguContextKey(10, true)),
    state.requestEpoch,
    "Ticket 10 question",
    "Ticket 10 answer",
  );
  state = { ...state, prompt: "Unsent ticket 10 draft" };

  state = resetOranguWindowState(state, oranguContextKey(20, true));
  assert.deepEqual(state.history, []);
  assert.equal(state.prompt, "");
  assert.equal(state.contextKey, "20:ticket");

  state = resetOranguWindowState(state, oranguContextKey(10, true));
  assert.deepEqual(state.history, []);
  assert.equal(state.prompt, "");
  assert.equal(state.contextKey, "10:ticket");
});

test("stale pending reply or failure from previous ticket does not clobber new ticket state", () => {
  let state = createInitialOranguWindowState(oranguContextKey(10, true));
  const oldEpoch = state.requestEpoch;
  state = beginOranguSubmit(state, oranguContextKey(10, true));

  state = resetOranguWindowState(state, oranguContextKey(20, true));
  state = { ...state, prompt: "New draft for ticket 20" };

  const afterLateReply = applyOranguReply(
    state,
    oldEpoch,
    "Ticket 10 question",
    "Stale ticket 10 reply",
  );
  assert.deepEqual(afterLateReply.history, []);
  assert.equal(afterLateReply.prompt, "New draft for ticket 20");
  assert.equal(afterLateReply.pending, false);

  const afterLateError = applyOranguError(state, oldEpoch, "Stale error");
  assert.equal(afterLateError.error, "");
  assert.equal(afterLateError.prompt, "New draft for ticket 20");
});

test("postJson passes AbortSignal to fetch", async () => {
  const originalFetch = globalThis.fetch;
  let receivedSignal;
  globalThis.fetch = async (_url, init) => {
    receivedSignal = init?.signal;
    throw new globalThis.DOMException("Aborted", "AbortError");
  };
  try {
    const controller = new globalThis.AbortController();
    controller.abort();
    await assert.rejects(
      postJson(
        "/api/orangu/chat",
        { prompt: "Help" },
        { signal: controller.signal },
      ),
      { name: "AbortError" },
    );
    assert.equal(receivedSignal, controller.signal);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
