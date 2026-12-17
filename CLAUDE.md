# winterval

Kettlebell program tracker (swings + clean & press, heavy/light days).
ClojureScript + Replicant, Tailwind/shadcn styles, fulcro-spec + guardrails tests.

## Keep the in-app guide current (required)

The Guide screen (`?` button, `?tab=guide`) explains how to use the app. Its
text is data in `src/winterval/guide.cljc`; shared words and marks are in
`src/winterval/vocab.cljc`.

The guide has two parts. `guide/quickstart` is what the `?` screen leads
with: at most 7 plain steps, a sentence or two each, for someone walking around a gym. Change it
only when the core loop changes (log, adjust sets, undo, timer). Everything
else goes in `guide/sections`, the full guide folded under it.

Any change to what a user sees or does (a new screen, button, rule, setting,
calendar mark or shortcut, or changed behaviour) updates `guide/sections` in
the same change. Then:

1. Add new tabs, outcomes, calendar marks and shortcuts to `vocab.cljc`, not
   to the views. Views and the guide both read them from there.
2. Run `bb test`. `winterval.guide-test` fails when a tab or calendar mark has
   no explanation, or a section links to a screen that doesn't exist.
3. Reseal the guide spec, because editing `sections` makes its seal stale:
   `(fulcro-spec.signature/reseal! "<abs path>/test/winterval/guide_test.cljc" <line>)`.

The tests can't spot a behaviour change that keeps the same words, so read the
guide section for the screen you touched.

## Other conventions

- All Malli schemas live in `src/winterval/malli_specs.cljc`.
- Engine and builders are pure `>defn`s with fulcro-spec specs sealed with
  `:covers` (fully qualified symbols; `reseal!` needs an absolute path).
- Styles and component attributes are maps (`views/styles`, `ui/recipes`).
- Tasks: `bb test`, `bb dev`, `bb release`, `bb serve`, `bb plan`, `bb certs`, `bb deploy`,
  `bb fmt`, `bb lint`, `bb hooks`.
- Style: cljfmt with `.cljfmt.edn` (community indentation; UI components
  and spec macros indent as blocks) and clj-kondo with `.clj-kondo/config.edn`,
  which fails on any warning. A threading form either fits one line or puts
  each step on its own line (`.clj-kondo/hooks/threading.clj`).
- `bb hooks` turns on `.githooks/pre-commit`: it checks the staged Clojure
  files with both. Fix formatting with `bb fmt`; don't skip the hook.
- After adding a dependency, refresh library lint configs:
  `clj-kondo --copy-configs --dependencies --lint "$(clojure -Spath -M:test)"`.

## Hosting

The phone uses the app at https://gym.local: an nginx container on a home
server, defined by `deploy/site.edn` and `deploy/nginx.conf` and run by
`bb deploy` (code in `bb/site.clj`). Keep it reproducible: change those
files and rerun the task, never the server by hand.

- Which server and where on it (SSH host, directory, bind address) stay out
  of git: `bb deploy` reads them from the 1Password Environment named by
  `:op-environment` in `deploy/site.edn`, through the 1Password CLI
  (`op environment`, 2.42+). Shell variables of the same names, then a
  git-ignored `deploy/.env`, override it. Names and meanings are in
  `site/server-env`.
  Never write these values into tracked files or commit messages.
  Machine-specific notes go in `CLAUDE.local.md` (git-ignored).

- `bb certs` makes a local CA and the server certificate in `deploy/certs/`
  (git-ignored: private keys). The phone trusts the CA once; a new CA means
  installing it on the phone again.
- `bb deploy` builds, renews the certificate when due, rsyncs to the server
  over one SSH connection, reloads or recreates the container, and checks
  the live build. `bb deploy --local` runs the same container here on 8443.
- The `gym.local` name is published on the LAN by mDNS, outside this repo.
- The phone's data belongs to the origin `https://gym.local`. Changing the
  host or port strands it there: move it with Settings → Backup and restore first.
