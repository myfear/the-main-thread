# Relaybook: a cohesive two-page website with Impeccable

Relaybook is a fictional shift handover tool. The example has a landing page with a contact form and a feature comparison for Solo and Crew. The form validates locally and never sends or saves anything.

[Companion article: Design a Cohesive Website with Impeccable](https://www.the-main-thread.com/p/impeccable-cohesive-website-design)

## Run both versions

Use Node.js 22 or newer and a modern browser. No npm dependencies are needed to serve the site.

```sh
node serve.mjs
```

Open [the starting website](http://127.0.0.1:4173/before/) and [the finished website](http://127.0.0.1:4173/site/). Use `node serve.mjs 4174` if the default port is busy; then change the port in those URLs. The server binds to loopback. Press Ctrl+C to stop it.

- `before/` has the same HTML content and form behavior with two unrelated stylesheets.
- `site/` has one shared stylesheet.
- `PRODUCT.md` records what the fictional product does. `DESIGN.md` records the resulting visual rules.

Follow **Compare features → Ask a question**. Try the form empty, then with a malformed email, then with made-up valid values. Only the valid submission displays “Demo complete. No message was sent.” Try the same path at a narrow viewport.

## Try Impeccable

Impeccable is optional for viewing the demo. In a separate practice copy of this folder, install the skill for Codex without hooks, or use the skill already installed for your project. The explicit install may require npm and network access.

```sh
DO_NOT_TRACK=1 npx impeccable install --providers=codex --scope=project --no-hooks
```

Reload Codex after installing. Use `$impeccable critique` for the reader journey and `$impeccable audit` for technical checks. Review the [upstream instructions](https://github.com/pbakaus/impeccable) when selecting a different version.
