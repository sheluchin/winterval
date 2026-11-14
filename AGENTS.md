# winterval

Kettlebell program tracker (swings + clean & press, heavy/light days).
ClojureScript + Replicant, Tailwind/shadcn styles, fulcro-spec + guardrails tests.

## Keep the in-app guide current (required)

The Guide screen (`?` button, `?tab=guide`) explains how to use the app. Its
text is data in `src/winterval/guide.cljc`; shared words and marks are in
`src/winterval/vocab.cljc`.

The guide has two parts. `guide/quickstart` is what the `?` screen leads
with: at most 7 one-line steps for someone walking around a gym. Change it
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
- Tasks: `bb test`, `bb dev`, `bb release`, `bb serve`, `bb plan`.
