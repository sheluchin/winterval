# winterval

A kettlebell training tracker for your phone. You pick your bells, up to
three lifts and two training days. winterval writes a heavy/light plan,
times your sets and moves you up a bell when you're ready.

<p>
  <img src="docs/screenshots/train.png" width="200" alt="Train: today's workout, with a small chart of the whole plan">
  <img src="docs/screenshots/timer.png" width="200" alt="The set timer counting down a minute">
  <img src="docs/screenshots/stats.png" width="200" alt="Stats: weekly work against the plan">
  <img src="docs/screenshots/guide-light.png" width="200" alt="The in-app guide in the light theme">
</p>

*Screenshots use made-up data.*

## What it does

- **Plans the work.** You train two days a week. Each lift is done on both
  days, once with a heavier bell and once with a lighter one. The light day
  grows a little each time you finish it, and the heavy day stays a bit
  easier. When the light day reaches its top, you move up a bell. The
  programming follows the heavy/light "nerd math" style of kettlebell
  training.
- **Times your sets.** Some lifts go every minute, others rest between sets.
  A countdown leads you in, and short ticks warn you before each beep, so
  you don't have to watch the screen. The screen stays on while the timer
  runs, and the timer carries on if the phone closes the app.
- **Keeps the log honest.** Tap ✓ Done, adjust the sets you actually did,
  and rate how hard it felt. Missed sets come back next time. ↶ undoes any
  change.
- **Shows where you are.** Stats charts each week's work against the plan,
  with your effort underneath, and says when the plan will finish.
- **Stays on your phone.** No account and no server: the data lives in the
  browser's storage on the phone. Back up to a text file and restore it on
  another phone. It works offline once installed.

<img src="docs/screenshots/welcome.png" width="200" align="right" alt="First run: pick your kettlebells">

## Using it

Open the app in Chrome on Android and choose **Add to Home screen**. The first
run asks for your bells, your lifts and your training days, which takes
about a minute. After that, Train shows today's workout.

The **?** button opens the guide. It starts with a seven-step quick start
and has a full explanation of every screen.

<br clear="right">

## Building

You need [Babashka](https://babashka.org), the
[Clojure CLI](https://clojure.org/guides/install_clojure), Java and Node.js.

```sh
npm install
bb dev        # hot-reloading dev build on http://localhost:8080
bb test       # engine, UI and guide specs on the JVM
bb release    # tests, then optimized JS and CSS in public/
bb serve      # serve public/ on the LAN on port 8090
```

The release build in `public/` is static files. Any host that serves them
over HTTPS works, and HTTPS is needed for the app to install and work
offline.

## GitHub Pages

Every push to `main` runs `.github/workflows/pages.yml`: it runs `bb release`
(tests included) and publishes `public/` to
https://sheluchin.github.io/winterval/. The app has no backend, so nothing
else is needed. Its data lives in the browser per origin, so moving from
another host means Settings → Backup and restore.

## Deploying to your own server

`bb deploy` is how I host it: an nginx container on a home server, with a
certificate from a local certificate authority so a phone on the LAN trusts
it.

1. Set the name and port in `deploy/site.edn` (`:host`, `:port`).
2. Run `bb certs`. It makes the CA and the server certificate in
   `deploy/certs/` (git-ignored) and prints how to install the CA on
   Android once.
3. Tell `bb deploy` where the server is. These values stay out of git:

   ```sh
   WINTERVAL_SSH=myserver            # SSH host; an ~/.ssh/config alias works
   WINTERVAL_DIR=/srv/winterval      # directory on the server
   WINTERVAL_BIND=                   # optional: address to publish port 443 on
   ```

   Put them in any one of these. Earlier ones win:
   - shell variables with these names
   - a `deploy/.env` file (git-ignored)
   - a [1Password Environment](https://www.1password.dev/environments) named
     by `:op-environment` in `deploy/site.edn`. `bb deploy` reads it with the
     1Password CLI (2.42 or newer), so the values never sit on disk. To
     create one:

     ```sh
     op environment create "winterval deploy"
     op environment secret create WINTERVAL_SSH --value myserver --environment "winterval deploy"
     ```
4. Run `bb deploy`. It builds, renews the certificate when due, copies the
   site over one SSH connection, starts or reloads the container, and checks
   that the new build is live. The server needs Docker and rsync.

`bb deploy --local` runs the same container on this machine on port 8443,
with no server settings needed.

Other tasks: `bb plan` prints a sample plan week by week, `bb lint` and
`bb fmt` check style, and `bb hooks` turns on the pre-commit check.

## How it's built

- [ClojureScript](https://clojurescript.org) with
  [Replicant](https://github.com/cjohansen/replicant) for rendering, and
  Tailwind CSS for styles.
- The training engine (`src/winterval/engine.cljc`) is pure functions from
  the plan and the log to today's workout. It runs and is tested on the JVM.
- [Malli](https://github.com/metosin/malli) schemas, all in
  `src/winterval/malli_specs.cljc`, checked at runtime with
  [Guardrails](https://github.com/fulcrologic/guardrails).
- Tests are [fulcro-spec](https://github.com/fulcrologic/fulcro-spec)
  specifications.
- The in-app guide is data (`src/winterval/guide.cljc`). Its tests fail when
  a screen or mark has no explanation.

## License

[MIT](LICENSE)
