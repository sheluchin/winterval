(ns winterval.views
  "Pure state -> hiccup. Events are data, handled in winterval.app/handle.
  Layout and typography live in `styles`; components in winterval.ui/recipes.

  Shneiderman's eight golden rules, and where each is handled:
    1 consistency       one `outcomes` map drives every Done/Partial button
                        and badge; one recipe per component
    2 shortcuts         keyboard keys (`shortcuts`), ?tab= links + manifest
                        shortcuts, Train opens by default
    3 feedback          toasts say what changed and what happens next;
                        timer beeps/vibrates; logged state on each card
    4 closure           `summary-card` after the last lift of a session
    5 error handling    inline field errors with how to fix; invalid input
                        never applied; unreadable storage kept, not dropped
    6 reversal          every data change is undoable from the toast or `u`
    7 locus of control  sound, vibration, rest length, training days, bells
    8 memory load       plain-language prescription, one next action per
                        card, past weeks and backup folded away"
  (:require [clojure.string :as str]
            [winterval.charts :as ch]
            [winterval.engine :as e]
            [winterval.guide :as guide]
            [winterval.icons :as icons]
            [winterval.model :as m]
            [winterval.nav :as nav]
            [winterval.timer :as t]
            [winterval.ui :as ui]
            [winterval.vocab :as voc]))

;; --- Styles ------------------------------------------------------------------

(def styles
  ;; minmax(0,1fr): the column may be narrower than its widest child's content,
  ;; so small phones never get a sideways scroll
  ;; Sized for a phone held at arm's length while walking around a gym: body
  ;; text 16px+, secondary text never below 14px, every tap target 44px+.
  ;; pb-44 clears the bottom tab bar plus a toast above it.
  ;; one padding/gap key per page: two would fight in Tailwind's CSS order
  {:shell       {:class ["mx-auto" "grid" "max-w-xl" "grid-cols-[minmax(0,1fr)]" "px-4"]}
   :shell-page  {:class ["gap-5" "pb-44"]}
   :shell-today {:class ["gap-3" "pb-24"]}
   :button-pair {:class ["grid" "grid-cols-2" "gap-2"]}
   ;; a lift's icon in its Today tab: text-sized, a little quieter than the name
   ;; a lift's icon before its name: text-sized, a little quieter than the name
   :lift-icon   {:class ["inline-block" "size-[1.15em]" "shrink-0" "align-[-0.2em]" "mr-1" "opacity-80"]}
   :nav-bar     {:class ["sticky" "top-0" "z-10" "flex" "items-center" "justify-between" "gap-3"
                         "bg-background" "pt-3" "pb-2"]}
   :screen-title {:class ["text-xl" "font-semibold"]}
   :tab-bar     {:class ["fixed" "inset-x-0" "bottom-0" "z-20" "border-t" "bg-background"
                         "px-2" "pt-2" "pb-[max(0.5rem,env(safe-area-inset-bottom))]"]}
   :tab-bar-inner {:class ["mx-auto" "max-w-xl"]}
   :stack       {:class ["grid" "grid-cols-[minmax(0,1fr)]" "gap-5"]}
   :stack-sm    {:class ["grid" "gap-4"]}
   :stack-tight {:class ["grid" "gap-2"]}
   :stack-xs    {:class ["grid" "gap-1"]}
   :between     {:class ["flex" "items-center" "justify-between" "gap-3"]}
   :inline      {:class ["flex" "items-center" "gap-3"]}
   :h2          {:class ["text-3xl" "font-semibold"]}
   :muted       {:class ["text-base" "text-muted-foreground"]}
   :muted-xs    {:class ["text-sm" "text-muted-foreground"]}
   :note        {:class ["text-sm" "italic" "text-muted-foreground" "break-words"]}
   :body        {:class ["text-base" "leading-relaxed"]}
   :strong-sm   {:class ["text-base" "font-medium"]}
   :num         {:class ["font-medium" "tabular-nums"]}
   :timer-sub   {:class ["text-lg" "text-muted-foreground"]}
   ;; Today's workout card: a band, then four fixed corners (bell, pace,
   ;; sets, reps), so each number is always in the same place
   :quad-card   {:class ["overflow-hidden"]}
   :text-center {:class ["text-center"]}
   ;; a page's sections, one on screen at a time: as many equal columns as sections
   :sections    {:class ["grid" "grid-flow-col" "auto-cols-fr" "gap-1" "rounded-lg" "bg-muted" "p-1"]}
   :section-btn {:class ["px-1" "text-sm" "leading-tight"]}
   ;; the running lift's modal <dialog>, filling the screen in the top
   ;; layer. Undoes the UA dialog box (margin, max size, border, Canvas
   ;; colours); grid only while open. The dialog and its ::backdrop contain
   ;; overscroll, so nothing behind scrolls; no panning or zooming either.
   ;; Taps still work
   :focus       {:class ["fixed" "inset-0" "m-0" "size-auto" "max-h-none" "max-w-none" "border-0"
                         "open:grid" "content-center" "gap-2" "overflow-hidden" "overscroll-contain"
                         "touch-none" "bg-background" "text-foreground" "p-4" "outline-none"
                         "backdrop:overflow-hidden" "backdrop:overscroll-contain"]}
   :band        {:class ["flex" "items-center" "justify-between" "gap-2" "border-b" "py-1.5" "pr-1.5" "pl-4"]}
   :band-name   {:class ["text-xl" "font-semibold" "leading-tight"]}
   :info-icon   {:class ["grid" "size-6" "place-items-center" "rounded-full" "border-2" "border-current"
                         "text-sm" "font-bold" "italic" "font-serif" "text-muted-foreground"]}
   :info-on     {:class ["text-foreground"]}
   :help        {:class ["grid" "gap-1" "border-b" "bg-muted" "px-4" "py-3"]}
   :quad        {:class ["grid" "grid-cols-2" "[&>*:nth-child(odd)]:border-r" "[&>*:nth-child(-n+2)]:border-b"]}
   :corner      {:class ["grid" "min-h-24" "min-w-0" "content-start" "px-4" "pt-2.5" "pb-3"]}
   :corner-live {:class ["bg-pick/15" "text-pick"]}
   :corner-label {:class ["text-sm" "font-semibold" "uppercase" "tracking-wide" "opacity-75"]}
   :corner-value {:class ["font-extrabold" "tabular-nums" "whitespace-nowrap"]}
   :corner-num  {:class ["text-4xl" "leading-tight"]}
   :corner-huge {:class ["text-6xl" "leading-none"]}
   :corner-words {:class ["text-2xl" "leading-tight" "pt-1.5"]}
   :corner-unit {:class ["text-lg" "font-semibold"]}
   :quad-body   {:class ["grid" "gap-3" "border-t" "p-4"]}
   ;; plan vs actual on the card: tappable name and Bell corner, today's picks
   :corner-tap  {:class ["text-left" "hover:bg-muted" "focus-visible:bg-muted"]}
   :name-tap    {:class ["min-h-11" "text-left"]}
   :diff-dot    {:class ["ml-1.5" "mr-1" "inline-block" "size-2" "rounded-full" "bg-pick" "align-middle"]}
   :pick-row    {:class ["grid" "grid-cols-[repeat(auto-fit,minmax(4.5rem,1fr))]" "gap-1"]}
   :plan-line   {:class ["flex" "items-center" "justify-between" "gap-2" "text-base"]}
   :plan-label  {:class ["flex" "items-center" "gap-2" "text-muted-foreground"]}
   :error       {:role "alert" :class ["text-base" "font-medium" "text-destructive"]}
   :check-row   {:class ["flex" "min-h-11" "items-center" "gap-3" "text-base" "font-medium"]}
   :checkbox    {:type "checkbox" :class ["size-6" "accent-current"]}
   :details     {:class ["rounded-xl" "border" "bg-card" "px-5" "py-4"]}
   :summary-el  {:class ["flex" "min-h-11" "cursor-pointer" "items-center" "font-semibold"]}
   :kbd         {:class ["rounded" "border" "bg-muted" "px-1.5" "py-0.5" "font-mono" "text-sm"]}
   ;; sits just above the bottom tab bar; one fixed place for toasts. They are
   ;; spoken by ariaNotify, or by :toast-live where the browser lacks it, so
   ;; the buttons' names aren't read out with the message.
   :toast       {:role "region" :aria-label "Notifications"
                 :class ["fixed" "inset-x-0" "bottom-[calc(4.5rem+env(safe-area-inset-bottom))]" "z-30"
                         "mx-auto" "max-w-xl" "px-4" "pb-2"]}
   :toast-card  {:class ["flex" "items-center" "gap-3" "rounded-xl" "border" "bg-popover" "p-3" "pl-4"
                         "text-base" "text-popover-foreground" "shadow-lg"]}
   :toast-text  {:class ["flex-1"]}
   :toast-live  {:aria-live "polite" :class ["sr-only"]}
   :h3          {:class ["text-xl" "font-semibold"]}
   :guide-list  {:class ["grid" "list-disc" "gap-3" "pl-5" "text-base" "leading-relaxed"]}
   :quick-list  {:class ["grid" "gap-2"]}
   :quick-item  {:class ["flex" "items-center" "gap-4" "rounded-xl" "border" "bg-card" "px-4" "py-3"
                         "text-lg" "font-medium" "leading-snug"]}
   :quick-num   {:class ["flex" "size-9" "shrink-0" "items-center" "justify-center" "rounded-full"
                         "bg-secondary" "text-lg" "font-semibold" "tabular-nums"]}
   ;; ! beats the button recipe's whitespace-nowrap and centring: long labels wrap
   :choice      {:class ["h-auto" "min-h-11" "justify-start!" "whitespace-normal!" "py-2" "text-left"]}
   :lift-edit   {:class ["grid" "gap-3" "rounded-lg" "bg-muted" "p-3"]}
   :two-col     {:class ["grid" "grid-cols-2" "gap-3"]}
   :bell-grid   {:class ["grid" "grid-cols-6" "gap-1.5"]}
   :welcome-lifts {:class ["grid" "grid-cols-2" "gap-1.5"]}
   :welcome-nav {:class ["flex" "items-center" "justify-between" "gap-3"]}
   ;; fully custom, per the progress guide: appearance none, no UA border,
   ;; clipped to its radius; the bar in the app's pick colour
   :welcome-progress {:class ["block" "h-2" "w-full" "appearance-none" "overflow-clip" "rounded-full" "border-0"
                              "bg-muted" "[&::-webkit-progress-bar]:bg-muted"
                              "[&::-webkit-progress-value]:bg-[var(--pick)]"
                              "[&::-moz-progress-bar]:bg-[var(--pick)]"]}
   :sr-only     {:class ["sr-only"]}
   :stepper-value {:class ["w-10" "text-center" "text-2xl" "font-semibold"]}
   :tiles       {:class ["grid" "grid-cols-3" "gap-3"]}
   :tile        {:class ["grid" "content-start" "gap-0.5" "rounded-xl" "border" "bg-card" "px-2.5" "py-2"]}
   :tile-value  {:class ["text-xl" "font-semibold" "leading-tight"]}
   :cal-grid    {:class ["grid" "grid-cols-7" "gap-0.5" "text-center"]}
   :cal-head    {:class ["py-1" "text-sm" "text-muted-foreground"]}
   :cal-cell    {:class ["flex" "h-12" "w-full" "flex-col" "items-center" "justify-center" "rounded-md"
                         "text-base" "leading-none" "tabular-nums"]}
   :cal-empty   {:class ["text-muted-foreground"]}
   :cal-mark    {:class ["mt-0.5" "text-sm" "leading-none"]}
   ;; amber, so it never reads as the blue outline of a Partial or open day
   :cal-today   {:class ["ring-2" "ring-offset-1" "ring-offset-card" "ring-[var(--viz-today)]"]}
   :legend      {:class ["flex" "flex-wrap" "items-center" "gap-x-4" "gap-y-1" "text-sm"
                         "text-muted-foreground"]}
   :legend-key  {:class ["inline-flex" "size-6" "items-center" "justify-center" "rounded" "text-xs"]}
   :legend-swatch {:class ["inline-block" "size-3" "rounded-sm"]}
   ;; the chart's Forecast column: faint gray, dashed outline
   :legend-forecast {:class ["border" "border-dashed" "border-[var(--viz-planned)]" "bg-[var(--viz-planned)]/30"]}
   :legend-dot  {:class ["inline-block" "size-2" "rounded-full" "bg-[var(--viz-label)]"]}
   :legend-line {:class ["inline-block" "w-3.5" "h-0" "border-t-2" "border-[var(--viz-strong)]"]}
   :readout     {:class ["font-semibold" "text-foreground" "tabular-nums"]}
   ;; --- plan editor: week strip, day cards, weekday chips, tap pickers
   :strip       {:class ["grid" "grid-cols-7" "gap-1" "text-center"]}
   :strip-col   {:class ["grid" "gap-1"]}
   :strip-head  {:class ["text-sm" "text-muted-foreground"]}
   :strip-cell  {:class ["flex" "h-9" "items-center" "justify-center" "rounded-md" "text-sm" "font-semibold"
                         "tabular-nums"]}
   :strip-on    {:class ["bg-primary" "text-primary-foreground"]}
   :strip-off   {:class ["bg-muted" "text-muted-foreground"]}
   :day-card    {:class ["grid" "grid-cols-[minmax(0,1fr)]" "gap-3" "rounded-xl" "border" "bg-card" "p-3"]}
   :day-fold    {:class ["flex" "min-h-12" "w-full" "items-center" "justify-between" "gap-3" "rounded-xl"
                         "border" "bg-card" "px-3" "text-left" "text-muted-foreground" "hover:bg-muted"]}
   :chips       {:class ["grid" "grid-cols-7" "gap-1"]}
   :chips-wide  {:class ["col-span-7" "mt-1"]}
   :chip        {:class ["flex" "h-12" "flex-col" "items-center" "justify-center" "rounded-md" "border"
                         "text-base" "font-semibold" "leading-none"]}
   :chip-mine   {:class ["border-transparent" "bg-pick" "text-pick-foreground"]}
   :chip-other  {:class ["border-transparent" "bg-muted" "text-muted-foreground"]}
   :chip-free   {:class ["bg-background" "hover:bg-muted"]}
   :chip-sub    {:class ["mt-1" "text-xs" "font-medium"]}
   :hint        {:class ["rounded-md" "bg-warn-soft" "px-3" "py-2" "text-sm" "font-medium" "text-warn"]}
   :ok-note     {:class ["text-sm" "font-medium" "text-muted-foreground"]}
   ;; lift | A | B: the HEAVY/LIGHT swap reads across a row
   :lift-grid   {:class ["grid" "grid-cols-[minmax(0,1fr)_4rem_4rem]" "items-center" "gap-2"]}
   :lift-tap    {:class ["min-h-12" "w-full" "rounded-md" "py-1" "text-left" "hover:bg-muted"]}
   :lift-name   {:class ["block" "text-base" "font-medium" "leading-tight"]}
   :rk          {:class ["inline-flex" "items-center" "gap-1.5" "text-base" "font-semibold" "tabular-nums"]}
   :rbadge      {:class ["inline-flex" "size-5" "items-center" "justify-center" "rounded" "text-xs" "font-bold"]}
   :rbadge-heavy {:class ["bg-primary" "text-primary-foreground"]}
   :rbadge-light {:class ["border" "border-foreground"]}
   :dashed      {:class ["min-h-11" "w-full" "rounded-lg" "border" "border-dashed" "border-input" "text-base"
                         "text-muted-foreground" "hover:bg-muted"]}
   :tap-grid    {:class ["grid" "grid-cols-4" "gap-1.5"]}
   :tap-wrap    {:class ["flex" "flex-wrap" "gap-1.5"]}
   :tap-bells   {:class ["grid" "grid-cols-[repeat(auto-fill,minmax(3rem,1fr))]" "gap-1.5"]}
   :tap-label   {:class ["text-xs" "font-semibold" "tracking-wide" "text-muted-foreground"]}
   :tap         {:class ["min-h-11" "rounded-md" "border" "px-1" "text-sm" "font-medium" "tabular-nums"]}
   :tap-on      {:class ["border-transparent" "bg-primary" "text-primary-foreground"]}
   :tap-free    {:class ["bg-background" "hover:bg-muted"]}
   ;; a label wrapping a hidden checkbox: the focus ring shows on the chip
   :check-chip  {:class ["flex" "flex-col" "items-center" "justify-center" "cursor-pointer" "select-none"
                         "has-focus-visible:ring-2" "has-focus-visible:ring-ring" "has-focus-visible:ring-offset-2"
                         "has-disabled:cursor-default"]}
   :tap-off     {:class ["border-transparent" "bg-muted" "text-muted-foreground" "opacity-60"]}
   :seg         {:class ["grid" "grid-cols-3" "gap-1" "rounded-lg" "bg-muted" "p-1"]}
   ;; five across: the Stats chart's range chips
   :seg-5       {:class ["grid" "grid-cols-5" "gap-1" "rounded-lg" "bg-muted" "p-1"]}
   ;; every segment sets aria-pressed "true" or "false": the muted text keys
   ;; off it, so it never fights :seg-on's text colour
   :seg-btn     {:class ["min-h-11" "rounded-md" "text-base" "font-medium" "aria-[pressed=false]:text-muted-foreground"]}
   ;; the outline shows the pick by shape, not colour alone
   :seg-on      {:class ["bg-background" "text-foreground" "shadow-sm" "ring-2" "ring-foreground/60"]}
   ;; ten numbers across a phone: narrow cells, still 44px tall
   :effort      {:class ["grid" "grid-cols-10" "gap-0.5" "rounded-lg" "bg-muted" "p-1"]}
   :effort-btn  {:class ["px-0" "text-sm" "tabular-nums"]}
   :layout      {:class ["grid" "gap-2" "rounded-xl" "border" "bg-card" "p-3" "text-left" "hover:bg-muted"]}
   :layout-on   {:class ["border-pick" "ring-2" "ring-pick"]}
   :full        {:class ["w-full"]}
   :grow        {:class ["min-w-0" "flex-1"]}
   :content-gap {:class ["grid" "gap-5"]}
   ;; --- Weeks: compact cards, so the plan, tiles and chart fit one screen
   :panel       {:class ["rounded-xl" "border" "bg-card" "text-card-foreground" "p-3"]}
   :panel-plain {:class ["border-border"]}
   :panel-ring  {:class ["border-ring"]}
   :lift-chips  {:class ["grid" "grid-cols-2" "gap-1.5"]}
   :lift-chip   {:class ["flex" "min-w-0" "items-center" "gap-1" "rounded-lg" "border" "px-2" "py-1.5" "text-sm" "font-medium"]}
   :chip-name   {:class ["min-w-0" "grow" "truncate" "text-left"]}
   :chip-kg     {:class ["shrink-0" "tabular-nums" "text-muted-foreground"]}
   :head-line   {:class ["text-lg" "font-semibold" "leading-tight"]}
   ;; a heading focused by script so screen readers start there: no ring
   :focus-target {:class ["outline-none"]}
   ;; Train's plan thumbnail: a tap target no taller than the heading beside it
   :plan-strip  {:class ["shrink-0" "rounded-md" "p-0.5" "cursor-pointer" "outline-none"
                         "focus-visible:ring-2" "focus-visible:ring-ring"]}
   :lift-chip-tap {:class ["min-h-11" "hover:bg-muted"]}
   ;; the selected week's days in the month calendar
   :cal-week    {:class ["rounded-md" "bg-muted"]}
   ;; where a new plan took over, between two calendar weeks
   :cal-rule    {:class ["col-span-7" "my-1" "border-t" "border-dashed" "border-foreground" "pt-1" "text-sm"
                         "text-muted-foreground"]}
   :week-session {:class ["border-t" "pt-3"]}})

(defn sx
  "Attribute map from named styles plus optional extra maps:
  (sx :between) (sx [:full :grow] {:on ...})"
  [ks & extra]
  (apply ui/merge-attrs (concat (map styles (if (keyword? ks) [ks] ks)) extra)))

;; --- Vocabulary (one source for every label) ---------------------------------

;; shared words and marks live in winterval.vocab, so the guide explains the
;; same ones the screens show
(def outcomes voc/outcomes)

(defn outcome-label [o] (get-in outcomes [o :label]))

(def roles {:heavy {:variant :default} :light {:variant :outline}})

(def tabs voc/tabs)

(def screens voc/screens)

(def tab-keys (into {} (map (fn [[k _ key]] [key k])) tabs))

(def weekdays voc/weekdays)

(defn weekday-name [k] (some (fn [[d n]] (when (= d k) n)) weekdays))

(def prefs [[:sound? "Beep"] [:vibrate? "Vibrate"]])

(defn pref-label [k] (some (fn [[p n]] (when (= p k) n)) prefs))

(defn theme-label [k] (some (fn [[t n]] (when (= t k) n)) voc/themes))

(def rest-options [30 45 60 90 120 180])

(def shortcuts voc/shortcuts)

;; --- Small pieces ------------------------------------------------------------

(defn outcome-badge [o]
  (let [{:keys [label mark badge]} (outcomes o)]
    (ui/badge badge (str mark " " label))))

(defn role-badge [role]
  (ui/badge (roles role) (str/upper-case (name role))))

(defn cycle* [state] (get-in state [:athlete :athlete/cycle]))
(defn log* [state] (get-in state [:athlete :athlete/log]))

(defn- ex [t] (m/exercises (:track/exercise t)))
(defn- ex-name [t] (:exercise/name (ex t)))

(defn- fam-icon
  "The small figure of lift family `family`, set before a lift's name."
  [family]
  (icons/lift-icon family (sx :lift-icon)))

(defn- lift-icon
  "The small figure of exercise `id`'s family."
  [id]
  (fam-icon (:exercise/family (m/exercises id))))

(defn- error-id [k] (str "err-" (name k)))

(defn- error-attrs
  "The input attributes that tie field `k` to its error (MWG forms):
  aria-invalid, and aria-describedby naming the message while it shows."
  [state k]
  (let [err? (some? (get-in state [:errors k]))]
    {:aria-invalid (str err?) :aria-describedby (when err? (error-id k))}))

(defn- field-error [state k]
  (when-let [msg (get-in state [:errors k])] [:p (sx :error {:id (error-id k)}) msg]))

;; --- Timer -------------------------------------------------------------------

(defn- alternating? [rx]
  (= :alternating (get-in m/exercises [(:rx/exercise rx) :exercise/sided])))

(defn- timer-phase [{:keys [timer now]}]
  (t/phase (dissoc timer :phase) now))

(defn timer-controls
  "Under the card's corners while its timer runs: what to do right now in
  words, the button that ends a set with rest, and Stop. The clock and the
  set in play are in the corners."
  [{:keys [timer] :as state}]
  (let [{:keys [rx mode done]} timer
        {:keys [phase] n :set} (timer-phase state)
        sets  (:rx/sets rx)
        rungs (:rx/rungs rx)
        unit  (if (and (= mode :fixed-rest) (> (count rungs) 1)) "ladder" "set")]
    [:div (sx :stack-sm)
     [:div (sx :timer-sub)
      (case phase
        :lead-in  (str "Get ready: " unit " 1 starts on the beep.")
        :finished "Log how it went below."
        :rest     (str "Rest. Then " unit " " (inc n) ".")
        :work     (if (= mode :emom)
                    (str "Do " (str/join "/" rungs) " now, then rest until the beep.")
                    (if (> (count rungs) 1)
                      (str (str/join "-" rungs) (when (alternating? rx) ", left then right each rung") ".")
                      (str (first rungs) " reps" (when (alternating? rx) " per side") "."))))]
     (when (and (= mode :fixed-rest) (< done sets) (not= phase :lead-in))
       (ui/button (sx :full {:size :lg :on {:click [[:timer/set-done]]}})
                  (str "Finished " unit " " (inc done) ", start rest")))
     (ui/button (sx :full {:variant :ghost :on {:click [[:timer/stop]]}}) "Stop timer")]))

;; --- Today -------------------------------------------------------------------

(defn- unlog-button
  "Rule 6: reopen a logged lift right where it was logged."
  [track-id session]
  (ui/button {:variant :outline :size :sm :aria-label "Undo this result"
              :on {:click [[:unlog track-id session]]}}
             "Undo"))

(defn sets-label
  "Shown wherever a logged lift's sets were adjusted."
  [n]
  (str n " set" (when (not= n 1) "s") " done"))

(defn- sets-stepper
  "Adjust the sets done, starting from the prescription. Fewer than planned
  makes the lift Partial (the step repeats); the badge and the note under
  the stepper say so at once. Each tap is reversed by the other button
  (rule 6), so there is no toast."
  [track-id session entry]
  (let [n       (e/sets-done entry)
        planned (:rx/sets (:log/rx entry))]
    [:div (sx :stack-xs)
     [:div (sx :between)
      [:span (sx :muted) "Sets done"]
      [:div (sx :inline)
       (ui/button {:variant :outline :size :step :aria-label "One set fewer" :disabled (zero? n)
                   :on {:click [[:adjust track-id session -1]]}} "−")
       [:span (sx [:num :stepper-value]) (str n)]
       (ui/button {:variant :outline :size :step :aria-label "One set more"
                   :on {:click [[:adjust track-id session 1]]}} "+")]]
     (cond
       (< n planned) [:div (sx :muted-xs) n " of " planned " planned: next time repeats this step."]
       (> n planned) [:div (sx :muted-xs) n " of " planned " planned."])]))

(defn- note-field
  "A note on a logged lift. Saved when the field loses focus or on Enter;
  clearing it removes the note."
  [track-id session entry label]
  (ui/input {:replicant/key (str "note-" (name track-id) "-" session)
             :type "text" :maxlength 500 :enterkeyhint "done"
             :aria-label (str "Note for " label)
             :placeholder "Add a note: grip, form, how it felt"
             :value (:log/note entry "")
             :on {:change [[:note track-id session :event/target.value]]}}))

(defn- effort-row
  "How hard a logged lift felt: 1 to 10, one tap; tapping the pick clears it."
  [track-id session entry label]
  (let [picked (:log/effort entry)
        {:keys [low high] title :label} voc/effort]
    [:div (sx :stack-xs)
     [:div (sx :between)
      [:span (sx :muted-xs) title]
      [:span (sx :muted-xs) low " · " high]]
     [:div (sx :effort {:role "group" :aria-label (str title " for " label)
                        :replicant/key (str "effort-" (name track-id) "-" session)})
      (for [n (range 1 11)]
        [:button (sx [:seg-btn :effort-btn (when (= n picked) :seg-on)]
                     {:type "button" :replicant/key (str n) :aria-pressed (str (= n picked))
                      :on {:click [[:effort track-id session (when (not= n picked) n)]]}})
         n])]]))

(defn- did-rx
  "A listed lift as done: its prescription with any other variation or bell."
  [rx actual]
  (merge rx actual))

(defn- plan-line
  "Under a listed lift done differently from the plan: what the plan said."
  [rx actual]
  (when actual
    [:div (sx :muted-xs) [:span (sx :diff-dot {:aria-hidden "true"})]
     "plan " (when (:rx/exercise actual) (str (:exercise/name (m/exercises (:rx/exercise rx))) " "))
     (:rx/kg rx) " kg"]))

(defn- note-line
  "A saved difficulty and note, shown under its lift in lists."
  [note effort]
  (when (or note effort)
    [:div (sx :note)
     (when effort (str/replace (:shown voc/effort) "{n}" (str effort)))
     (when (and note effort) " · ")
     (when note (str "“" note "”"))]))

(defn- corner
  "One of a card's four corners: label on top, the big value under it. A
  corner showing the running clock is highlighted and its number larger.
  `body` replaces the value (the sets stepper once logged). A corner with
  :plan differs from the plan today: a dot, and the planned value struck
  through. With `on-click` the corner is a button."
  ([cell] (corner cell nil nil))
  ([cell body] (corner cell body nil))
  ([{:keys [label value unit extra live plan]} body on-click]
   [(if on-click :button :div)
    (sx [:corner (when live :corner-live) (when on-click :corner-tap)]
        (when on-click {:type "button" :on {:click on-click} :aria-label (str label ": change for today")}))
    [:span (sx :corner-label) label (when plan [:span (sx :diff-dot {:aria-hidden "true"})])]
    (or body
        ;; one size class only: Tailwind's CSS order, not the class order,
        ;; would decide between two
        [:span (sx [:corner-value (cond (and live (re-matches #"\d+" value)) :corner-huge
                                        (> (count value) 6)                  :corner-words
                                        :else                                :corner-num)])
         value (when unit [:small (sx :corner-unit) " " unit])])
    (when plan [:span (sx :muted-xs) "plan " [:s plan]])
    (when extra [:span (sx :muted-xs) extra])]))

(declare tap)

(defn- owned-bells
  "Bells to pick from for today: the ones owned, plus the plan's."
  [state planned-kg]
  (sort (distinct (conj (vec (get-in state [:athlete :athlete/bells-kg])) planned-kg))))

(defn- actual-picker
  "Chips for today's variation or bell, the plan's marked; one tap picks."
  [state id session kind rx did]
  (let [planned-ex (:rx/exercise rx)
        fam        (get-in m/exercises [planned-ex :exercise/family])]
    [:div (sx :stack-xs)
     [:span (sx :muted-xs) (if (= kind :variation) "Variation today" "Bell today")]
     [:div (sx :pick-row {:role "group" :aria-label (if (= kind :variation) "Variation today" "Bell today")})
      (if (= kind :variation)
        (for [{vid :exercise/id short :exercise/variation} (:family/variations (m/family-index fam))]
          (tap {:key vid :on? (= vid (:rx/exercise did))
                :label [:span short (when (= vid planned-ex) [:span (sx :chip-sub) " · plan"])]}
               [[:actual/set id session {:rx/exercise vid}]]))
        (for [kg (owned-bells state (:rx/kg rx))]
          (tap {:key kg :on? (= kg (:rx/kg did)) :aria (str kg " kg")
                :label [:span kg (when (= kg (:rx/kg rx)) [:span (sx :chip-sub) " · plan"])]}
               [[:actual/set id session {:rx/kg kg}]])))]]))

(defn- actual-note
  "Under a card that differs from the plan today: what differs, and the
  way to keep it, when the plan can take it without starting over."
  [id session rx did]
  (let [ex-changed? (not= (:rx/exercise rx) (:rx/exercise did))]
    [:div (sx :stack-xs)
     [:p (sx :muted-xs) "Different from the plan today. Progress follows the plan and the sets you do."]
     (when (or (not ex-changed?) (e/swappable? m/exercises (:rx/exercise rx) (:rx/exercise did)))
       (ui/button (sx :full {:variant :outline :on {:click [[:actual/to-plan id session]]}})
                  "Use this in the plan from now on"))]))

(defn- corner-stepper
  "A sets count with − and + in the sets corner: the sets to do before
  logging, the sets done after. − stops at `floor`."
  [n floor less more]
  [:div (sx :inline)
   (ui/button {:variant :outline :size :icon :aria-label "One set fewer" :disabled (<= n floor)
               :on {:click less}} "−")
   [:span (sx [:num :stepper-value]) (str n)]
   (ui/button {:variant :outline :size :icon :aria-label "One set more"
               :on {:click more}} "+")])

(defn- done-button [id]
  (let [{:keys [label mark]} (outcomes :done)]
    (ui/button (sx :full {:variant :outline :size :lg :on {:click [[:log id :done]]}})
               (str mark " " label))))

(defn slot-card
  "A lift on Today: a band with its name, HEAVY/LIGHT (or the logged
  result) and an (i) for how to do it, then four fixed corners: bell, pace,
  sets, reps. While its timer runs, pace and sets show the clock and the
  set in play; once logged, the sets corner adjusts the sets done."
  [state session {:keys [track rx entry]}]
  (let [id      (:track/id track)
        ;; what today is done as: the plan, or another variation or bell
        did0    (merge rx (if entry (:log/actual entry) (get-in state [:actual/today id])))
        differs? (not= rx did0)
        ;; sets picked before logging: the timer runs them, Done logs them
        pre-n   (when-not entry (get-in state [:sets/today id]))
        did     (cond-> did0 pre-n (assoc :rx/sets pre-n))
        did-ex  (m/exercises (:rx/exercise did))
        sided   (:exercise/sided did-ex)
        timing? (= id (get-in state [:timer :track]))
        help?   (contains? (:help/open state) id)
        picker  (let [[oid kind] (:actual/open state)] (when (= oid id) kind))
        [bell pace sets reps] (e/rx-cells sided did)
        bell    (cond-> bell (not= (:rx/kg rx) (:rx/kg did)) (assoc :plan (str (:rx/kg rx))))
        [pace sets] (if timing?
                      (e/live-cells did (get-in state [:timer :mode]) (timer-phase state))
                      [pace sets])]
    (ui/card (sx [:quad-card] {:density :flush :replicant/key (str id)})
      [:div (sx :band)
       [:div (sx :stack-xs)
        [:div (sx :inline)
         [:button (sx :name-tap {:type "button" :aria-expanded (= picker :variation)
                                 :aria-label (str (:exercise/name did-ex) ": change the variation for today")
                                 :on {:click [[:actual/open id :variation]]}})
          [:span (sx :band-name) (:exercise/name did-ex)] [:span (sx :muted-xs) " ▾"]]
         (if entry (outcome-badge (:log/outcome entry)) (role-badge (:track/role track)))]
        (when (not= (:rx/exercise rx) (:rx/exercise did))
          [:span (sx :muted-xs) [:span (sx :diff-dot {:aria-hidden "true"})] "plan " [:s (ex-name track)]])]
       (ui/button {:variant :ghost :size :icon :aria-label "How to do it" :aria-expanded help?
                   :on {:click [[:card/help id]]}}
                  [:span (sx [:info-icon (when help? :info-on)]) "i"])]
      (when help?
        [:div (sx :help)
         [:p (sx :body) (e/describe sided did)]
         [:p (sx :muted) "About " (js/Math.round (e/rx-minutes m/exercises did (:rx/sets did))) " min."]])
      [:div (sx :quad)
       (corner bell nil [[:actual/open id :bell]])
       (corner pace)
       (cond
         entry   (corner {:label "Sets done"}
                         (corner-stepper (e/sets-done entry) 0
                                         [[:adjust id session -1]] [[:adjust id session 1]]))
         timing? (corner sets)
         :else   (corner (cond-> sets pre-n (assoc :plan (str (:rx/sets rx))))
                         (corner-stepper (:rx/sets did) 1 [[:sets/plan id -1]] [[:sets/plan id 1]])))
       (corner reps)]
      [:div (sx :quad-body)
       (when picker (actual-picker state id session picker rx did))
       (when differs? (actual-note id session rx did))
       (when pre-n
         [:p (sx :muted-xs) pre-n " sets today; the plan says " (:rx/sets rx) "."
          (when (< pre-n (:rx/sets rx)) " Fewer is Partial: next time repeats this step.")])
       (cond
         entry   [:div (sx :stack-sm)
                  (let [n (e/sets-done entry) planned (:rx/sets (:log/rx entry))]
                    (cond
                      (< n planned) [:div (sx :muted-xs) n " of " planned " planned: next time repeats this step."]
                      (> n planned) [:div (sx :muted-xs) n " of " planned " planned."]))
                  (effort-row id session entry (ex-name track))
                  (note-field id session entry (ex-name track))
                  (unlog-button id session)]
         timing? (timer-controls state)
         ;; side by side, so the whole lift fits one phone screen
         :else   [:div (sx :button-pair)
                  (ui/button (sx :full {:size :lg :on {:click [[:timer/start id]]}})
                             "Start timer")
                  (done-button id)])
       ;; one way to log: Done, then lower Sets done if you stopped short
       (when (and timing? (not entry)) (done-button id))])))

(declare schedule* today-date)

(defn summary-card
  "Rule 4: a clear end to the session before moving on."
  [state session]
  (let [cyc     (cycle* state)
        log     (log* state)
        days    (:cycle/week cyc)
        day     (nth days (mod session (count days)))
        week    (inc (quot session (count days)))
        entries (filter #(= session (:log/session %)) log)
        next    (first (filter #(= (e/current-session cyc log) (:session %)) (schedule* state)))]
    (ui/card {:emphasis :ring}
      (ui/card-header {}
        (ui/card-title {} "Session complete")
        (ui/card-description {} "Week " week " · Day " (:day/label day)))
      (ui/card-content (sx :stack-sm)
        (for [{:log/keys [track rx outcome] :as entry} entries
              :let [t    (e/track cyc track)
                    step (e/next-step cyc m/exercises log track)]]
          [:div (sx :stack-xs {:replicant/key (str track)})
           [:div (sx :between)
            [:span (sx :strong-sm) (lift-icon (:track/exercise t)) (ex-name t) " · " (e/fmt-rx rx)]
            [:div (sx :inline) (outcome-badge outcome) (unlog-button track session)]]
           (sets-stepper track session entry)
           (effort-row track session entry (ex-name t))
           (note-field track session entry (ex-name t))
           [:div (sx :muted-xs)
            (case (:kind step)
              :advance       (str "Next time: " (e/fmt-rx (:rx step)))
              :hold          (str "Next time: " (e/fmt-rx (:rx step)) " again (top of this cycle)")
              :repeat        (str "Next time repeats " (e/fmt-rx (:rx step)))
              :follows-light "Next heavy session is set after your light day")]])
        (when next
          [:p (sx :muted) "Next session: Day " (:day next) ", " (ch/fmt-date (:date next)) "."]))
      (ui/card-footer {}
        (ui/button (sx :full {:size :lg :on {:click [[:dismiss-summary]]}}) "Show next session")))))

(defn complete-banner [state]
  (let [cyc  (cycle* state)
        next (e/promote cyc (get-in state [:athlete :athlete/bells-kg]))]
    (ui/card {:emphasis :ring}
      (ui/card-header {}
        (ui/card-title {} "Cycle complete")
        (ui/card-description {}
          (if next
            "Your heavy bell becomes the light one; the next bell up becomes heavy. You can undo this."
            (str "No heavier bell in your list. Add one in " (voc/path :settings :bells) ", or keep going at these weights."))))
      (when next
        (ui/card-footer {}
          (ui/button (sx :full {:size :lg :on {:click [[:promote]]}}) "Move up a bell"))))))

(defn today-view [state]
  (let [cyc     (cycle* state)
        log     (log* state)
        summary (:summary state)]
    (if (and summary (> (e/current-session cyc log) summary))
      [:div (sx :stack) (summary-card state summary)]
      (let [{:keys [session week day slots]} (e/today cyc m/exercises log)]
        [:div (sx :stack)
         (when (e/cycle-complete? cyc log) (complete-banner state))
         ;; first run: point at the guide until something is logged
         (when (empty? log)
           (ui/card {}
             (ui/card-content (sx :between)
               [:p (sx :body) "New here? It takes a minute to read."]
               (ui/button {:variant :outline :size :sm :on {:click [[:tab :guide]]}} "Quick start"))))
         (when-let [due (e/backup-due (:athlete state) (:backup/last state) (today-date state))]
           [:div (sx :between {:role "status"})
            [:p (sx :muted-xs)
             (if (= :never due)
               (:never voc/backup-nudge)
               (str/replace (:ago voc/backup-nudge) "{n}" (str due)))]
            (ui/button {:variant :outline :size :sm :on {:click [[:backup/share]]}}
                       (:button voc/backup-nudge))])
         ;; kept to two short lines, so a lift fits one screen under it; the
         ;; plan at a glance sits beside them and opens Stats
         [:div (sx :between)
          [:div (sx :stack-xs)
           [:h2 (sx :h3) "Week " week " · Day " (:day/label day)]
           (let [row (first (filter #(= session (:session %)) (schedule* state)))]
             (cond
               (:late-from row)
               [:p (sx :muted-xs) "Missed " (ch/fmt-date (:late-from row)) ". Do it today; later sessions move with it."]
               ;; a rest day, or training on an extra day: either is fine
               (and row (pos? (compare (:date row) (today-date state))))
               [:p (sx :muted-xs) "Planned for " (ch/fmt-date (:date row))
                ". Training today moves later sessions up."]
               :else
               [:p (sx :muted-xs) (weekday-name (e/weekday (e/date->day (today-date state))))]))]
          (let [pw (e/plan-weeks m/exercises (schedule* state))]
            (when (> (count pw) 1)
              (let [label (str "Week " week " of " (count pw) ". Open Stats")]
                [:button (sx :plan-strip {:type "button" :title label :on {:click [[:tab :weeks]]}})
                 (ch/plan-strip pw week label)])))]
         ;; one lift on screen at a time; tabs switch, a mark shows what's logged
         (let [ids  (map (comp :track/id :track) slots)
               cur  (or (some #{(:today/lift state)} ids)
                        (some #(when-not (:entry %) (:track/id (:track %))) slots)
                        (first ids))
               s    (some #(when (= cur (:track/id (:track %))) %) slots)
               nxt  (some #(when (and (not (:entry %)) (not= cur (:track/id (:track %)))) %) slots)]
           (list
            (when (> (count slots) 1)
              [:div (sx :sections {:role "group" :aria-label "Lifts" :replicant/key "lift-tabs"})
               (for [{:keys [track entry]} slots :let [id (:track/id track)]]
                 [:button (sx [:seg-btn :section-btn (when (= id cur) :seg-on)]
                              {:type "button" :replicant/key (name id) :aria-pressed (str (= id cur))
                               :on {:click [[:today/lift id]]}})
                  (when entry (str (:mark (outcomes (:log/outcome entry))) " "))
                  (fam-icon (:exercise/family (m/exercises (:track/exercise track))))
                  (ex-name track)])])
            (slot-card state session s)
            (when (and (:entry s) nxt)
              (ui/button (sx :full {:size :lg :replicant/key "next"
                                    :on {:click [[:today/lift (:track/id (:track nxt))]]}})
                         "Next: " (ex-name (:track nxt)) " ›"))))
         ;; while a lift's timer runs, its card fills the screen in a modal
         ;; <dialog> and nothing behind it scrolls or takes a tap, so a stray
         ;; touch on a phone put down can't move it away. A close request
         ;; (Esc, Android's back gesture) closes it, and closing stops the
         ;; timer. Keyed, so the 250 ms ticks patch it, never reopen it.
         ;; The dialog itself takes focus, not its first button (the lift's
         ;; name), so Space and Enter don't press a button there
         (when-let [s (some #(when (= (get-in state [:timer :track]) (:track/id (:track %))) %) slots)]
           [:dialog (sx :focus {:replicant/key "timer"
                                :replicant/on-mount (fn [{:replicant/keys [node]}]
                                                      (.showModal node)
                                                      (.focus node))
                                :tabindex -1
                                :aria-label (str (ex-name (:track s)) " timer")
                                :on {:close [[:timer/stop]]}})
            [:p (sx :muted) "Week " week " · Day " (:day/label day)]
            (slot-card state session s)])]))))

;; --- Plan --------------------------------------------------------------------

(defn local-date
  "Local YYYY-MM-DD of the instant `ms` (epoch millis). Temporal (Chrome
  144+) where the browser has it, else the Date fields. The instant comes
  from the caller, never Temporal.Now, so a faked Date clock (Playwright's
  clock.install) still sets the day."
  [ms]
  (if (exists? js/Temporal)
    (let [^js now     (.-Now js/Temporal)
          ^js instant (.fromEpochMilliseconds (.-Instant js/Temporal) ms)
          ^js zdt     (.toZonedDateTimeISO instant (.timeZoneId now))]
      (.toString (.toPlainDate zdt)))
    (let [d   (js/Date. ms)
          pad #(.padStart (str %) 2 "0")]
      (str (.getFullYear d) "-" (pad (inc (.getMonth d))) "-" (pad (.getDate d))))))

(defn today-date
  "Local YYYY-MM-DD for the state's clock."
  [state]
  (local-date (:now state)))

(defn schedule* [state]
  (e/schedule (cycle* state) m/exercises (log* state) (today-date state)))

(defn- session-row
  "One dated session in the timeline: logged lifts carry their outcome.
  Only the session the Train tab shows (`nxt`) is tagged: Due, or
  Next when it's planned for a later day. A session merely dated today
  isn't tagged, so an unfinished earlier session can't be outshone by it."
  [cyc today s & [nxt]]
  [:div (sx :stack-tight {:replicant/key (str "s" (:session s))})
   [:div (sx :between)
    [:div (sx :strong-sm) (ch/fmt-date (:date s)) " · Day " (:day s)]
    (when (= s nxt)
      (if (pos? (compare (:date s) today))
        (ui/badge {:variant :outline} "Next")
        (ui/badge {} "Due")))]
   (when-let [late (:late-from s)]
     [:div (sx :muted-xs) "Moved from " (ch/fmt-date late) " (missed)"])
   (for [{:keys [track rx outcome sets note effort actual]} (:slots s)
         :let [t (e/track cyc track) did (did-rx rx actual)]]
     [:div {:replicant/key (str track)}
      [:div (sx :plan-line)
       [:span (sx :plan-label)
        [:span (lift-icon (:rx/exercise did)) (:exercise/name (m/exercises (:rx/exercise did)))]
        (role-badge (:track/role t))]
       [:span (sx :inline)
        [:span (sx :num) (e/fmt-rx did)]
        (when sets [:span (sx :muted-xs) (sets-label sets)])
        (when outcome (outcome-badge outcome))]]
      (plan-line rx actual)
      (note-line note effort)])])

;; --- Plan setup, editor and history -------------------------------------------

(declare folded)

(defn- ex-name* [id] (get-in m/exercises [id :exercise/name] (name id)))

;; --- Plan editor: one card per training day ----------------------------------

(defn- short-day [wd] (subs (weekday-name wd) 0 3))

(defn- owners
  "weekday -> index of the training day on it, for the draft."
  [groups]
  (into {} (for [[g {:setup/keys [days]}] (map-indexed vector groups), wd days] [wd g])))

(defn- week-strip
  "Monday to Sunday at a glance: the training day and turn on each weekday."
  [draft]
  [:ol (sx :strip {:aria-label "Your week"})
   (for [{:keys [weekday sessions]} (e/week-plan draft)
         :let [label (str/join "/" (map :label sessions))]]
     [:li (sx :strip-col {:replicant/key (name weekday)})
      [:span (sx :strip-head) (subs (weekday-name weekday) 0 1)]
      [:span (sx [:strip-cell (if (seq sessions) :strip-on :strip-off)]
                 {:aria-label (str (weekday-name weekday) ": " (if (seq sessions) (str "Day " label) "Rest"))})
       (if (seq sessions) label "–")]])])

(defn- day-chips
  "Seven weekday chips for training day `g`: tap one to put the day on it,
  or to take it off again. A chip another day uses shows that day's number;
  tapping it moves the weekday here."
  [g days own]
  [:div (sx :chips {:role "group" :aria-label (str "Day " (inc g) " weekdays")})
   (for [[wd nm] weekdays
         :let [o     (own wd)
               mine? (= o g)
               other (when (and o (not mine?)) (inc o))]]
     [:button (sx [:chip (cond mine? :chip-mine other :chip-other :else :chip-free)]
                  {:type "button" :replicant/key (name wd) :aria-pressed (str (boolean mine?))
                   :aria-label (str nm (cond mine? ", on" other (str ", Day " other "'s. Move here") :else ", off"))
                   :on {:click [[:plan/toggle-day g wd]]}})
      (subs nm 0 1)
      (when other [:span (sx :chip-sub) other])])
   (let [k (count days)]
     (when (not= 2 k)
       [:p (sx [:hint :chips-wide] {:role "status"})
        (case k
          0 "Tap two weekdays for this day."
          1 (str (short-day (first days)) " is A; the next weekday you tap becomes B.")
          (str "On " k " weekdays: tap " (- k 2) " to take " (if (= 3 k) "it" "them") " off."))]))])

(defn- role-kg [role kg]
  [:span (sx :rk)
   [:span (sx [:rbadge (if (= :heavy role) :rbadge-heavy :rbadge-light)] {:aria-hidden true})
    (if (= :heavy role) "H" "L")]
   kg])

(defn- tap
  "A small choice button: picked, free, or off (already in use)."
  [{:keys [on? off? label aria key]} actions]
  [:button (sx [:tap (cond on? :tap-on off? :tap-off :else :tap-free)]
               {:type "button" :replicant/key (str key) :aria-pressed (str (boolean on?)) :disabled (boolean off?)
                :aria-label aria :on {:click actions}})
   label])

(defn- check-chip
  "A native checkbox drawn as a chip, for picking several of a set: the
  label is the chip, the box is visually hidden but still the control
  (keyboard, screen readers, form semantics). `off?` locks it as it is."
  [{:keys [on? off? label key name]} actions]
  [:label (sx [:tap :check-chip (if on? :tap-on :tap-free)] {:replicant/key (str key)})
   [:input {:type "checkbox" :class ["sr-only"] :name name :value (if (keyword? key) (clojure.core/name key) (str key))
            :checked (boolean on?) :disabled (boolean off?) :on {:change actions}}]
   label])

(defn- lift-editor
  "Pickers for lift `i` of training day `g`: exercise, variation, then the
  light and heavy bell, each one tap."
  [g i {:keys [groups bells used]}]
  (let [lifts (get-in groups [g :setup/lifts])
        {:lift/keys [exercise light-kg heavy-kg]} (nth lifts i)
        fam   (get-in m/exercises [exercise :exercise/family])
        free? (fn [f] (some #(or (= exercise (:exercise/id %)) (not (used (:exercise/id %))))
                            (:family/variations f)))
        bell-row (fn [label k value]
                   [:div (sx :stack-xs)
                    [:span (sx :tap-label) label]
                    [:div (sx :tap-bells)
                     (for [kg bells]
                       (tap {:on? (= kg value) :label kg :key kg :aria (str label " " kg " kg")}
                            [[:plan/set-lift g i k kg]]))]])]
    [:div (sx :lift-edit)
     [:div (sx :between)
      [:span (sx :strong-sm) "Lift " (inc i)]
      [:span (sx :muted-xs) (if (even? i) "HEAVY on A, LIGHT on B" "LIGHT on A, HEAVY on B")]]
     [:div (sx :tap-grid)
      (for [f m/families]
        (tap {:on? (= fam (:family/id f)) :off? (not (free? f)) :key (:family/id f)
              :label (list (fam-icon (:family/id f)) (:family/name f))}
             [[:plan/set-family g i (name (:family/id f))]]))]
     (let [vars (:family/variations (m/family-index fam))]
       (when (> (count vars) 1)
         [:div (sx :tap-wrap {:role "group" :aria-label "Variation"})
          (for [{:exercise/keys [id variation]} vars]
            (tap {:on? (= id exercise) :off? (and (used id) (not= id exercise)) :label variation :key id}
                 [[:plan/set-lift g i :lift/exercise (name id)]]))]))
     (bell-row "LIGHT" :lift/light-kg light-kg)
     (bell-row "HEAVY" :lift/heavy-kg heavy-kg)
     [:div (sx :between)
      (if (> (count lifts) 1)
        (ui/button {:variant :ghost :size :sm :on {:click [[:plan/remove-lift g i]]}} "Remove lift")
        [:span])
      (ui/button {:variant :outline :size :sm :on {:click [[:plan/open nil]]}} "Done")]]))

(defn- lift-rows
  "Training day `g`'s lifts with their role and bell on its A and B weekday,
  side by side, so the swap reads across each row."
  [g {:setup/keys [lifts days]} {:keys [open] :as edit}]
  (let [[a b] days]
    [:div (sx :stack-xs)
     [:div (sx [:lift-grid :muted-xs])
      [:span "Lift"]
      [:span "A · " (if a (short-day a) "?")]
      [:span "B · " (if b (short-day b) "?")]]
     (for [[i {:lift/keys [exercise light-kg heavy-kg]}] (map-indexed vector lifts)
           :let [kg  (fn [r] (if (= :heavy r) heavy-kg light-kg))
                 ra  (e/role-in-turn i 0)
                 rb  (e/role-in-turn i 1)
                 {:exercise/keys [family variation]} (m/exercises exercise)
                 t   [:lift g i]]]
       [:div (sx :stack-xs {:replicant/key (str i)})
        [:button (sx [:lift-grid :lift-tap]
                     {:type "button" :aria-expanded (= t open)
                      :aria-label (str (ex-name* exercise) ": A " (name ra) " " (kg ra) " kg, B "
                                       (name rb) " " (kg rb) " kg. Change")
                      :on {:click [[:plan/open t]]}})
         [:span (sx :grow)
          [:span (sx :lift-name) (fam-icon family) (get-in m/family-index [family :family/name] (ex-name* exercise))]
          [:span (sx :muted-xs) variation]]
         (role-kg ra (kg ra))
         (if b (role-kg rb (kg rb)) [:span (sx :muted) "–"])]
        (when (= t open) (lift-editor g i edit))])]))

(defn- day-card [g {:setup/keys [lifts days] :as grp} {:keys [open groups own] :as edit}]
  (let [title (str "Day " (inc g))]
    (if (and open (not= g (second open)))
      ;; another day's lift is open: this one folds to a line
      [:button (sx :day-fold {:type "button" :replicant/key (str "d" g) :on {:click [[:plan/open nil]]}})
       [:span (sx :h3) title]
       [:span (sx :muted-xs)
        (if (seq days) (str/join " + " (map short-day days)) "No weekdays")
        " · " (count lifts) (if (= 1 (count lifts)) " lift" " lifts")]]
      [:section (sx :day-card {:replicant/key (str "d" g) :aria-label title})
       [:div (sx :between)
        [:h3 (sx :h3) title]
        (when (> (count groups) 1)
          (ui/button {:variant :ghost :size :sm :on {:click [[:plan/remove-day g]]}} "Remove day"))]
       (day-chips g days own)
       (if (seq lifts)
         (lift-rows g grp edit)
         [:p (sx :hint) "No lifts yet. Add one, or remove " title "."])
       (when (< (count lifts) 3)
         [:button (sx :dashed {:type "button" :on {:click [[:plan/add-lift g]]}}) "+ Add a lift"])])))

(defn- seg
  "A row of 1 2 3 for the shape picker."
  [label k value]
  [:div (sx :stack-xs)
   [:span (sx :strong-sm) label]
   [:div (sx :seg {:role "group" :aria-label label})
    (for [n [1 2 3]]
      [:button (sx [:seg-btn (when (= n value) :seg-on)]
                   {:type "button" :replicant/key (str n) :aria-pressed (str (= n value))
                    :on {:click [[:plan/shape-set k n]]}})
       n])]])

(defn- shape-picker
  "Building from scratch: how many training days, lifts on each, and which
  weekdays. Applying keeps the lifts already picked in their slots."
  [{:keys [days lifts layout]}]
  [:div (sx :stack)
   [:p (sx :muted) "Start with the shape of your week, then pick the lifts."]
   (seg "Training days" :days days)
   (seg "Lifts per day" :lifts lifts)
   [:div (sx :stack-tight)
    [:span (sx :strong-sm) "Weekdays"]
    (for [[i l] (map-indexed vector (e/layouts days))
          :let [on? (= i layout)]]
      [:button (sx [:layout (when on? :layout-on)]
                   {:type "button" :replicant/key (str i) :aria-pressed (str on?)
                    :on {:click [[:plan/shape-set :layout i]]}})
       [:span (sx :strong-sm) (str/join ", " (map #(str/join " + " (map short-day %)) l))]
       (week-strip {:setup/groups (mapv (fn [d] {:setup/lifts [] :setup/days d}) l)})])]
   (ui/button (sx :full {:size :lg :on {:click [[:plan/shape-apply]]}})
              "Next: pick " (* days lifts) (if (= 1 (* days lifts)) " lift" " lifts"))
   (ui/button (sx :full {:variant :ghost :on {:click [[:plan/shape-close]]}}) "Back to the days")])

(defn- save-note
  "What Save will do, before it's tapped."
  [state draft]
  (let [cyc (cycle* state)]
    (case (e/save-kind m/exercises (e/cycle-setup cyc) draft)
      :same  [:p (sx :muted-xs) "No changes yet."]
      :days  [:p (sx :ok-note) "Keeps your progress: only weekdays move."]
      :lifts [:p (sx :ok-note) "Keeps your progress: same lifts in another variation or with other bells."]
      :new   [:p (sx :hint) (if (seq (log* state))
                              "Starts a new plan today: a lift changed to a different exercise, or training days changed, so progress resets."
                              "Replaces the plan. Nothing is logged yet, so nothing is lost.")])))

(defn- plan-editor [state]
  (let [draft  (:plan/draft state)
        groups (:setup/groups draft)
        lifts  (mapcat :setup/lifts groups)
        errs   (e/setup-errors m/exercises draft)
        edit   {:open   (:plan/open state)
                :groups groups
                :own    (owners groups)
                :bells  (sort (distinct (concat (get-in state [:athlete :athlete/bells-kg])
                                                (mapcat (juxt :lift/light-kg :lift/heavy-kg) lifts))))
                :used   (set (map :lift/exercise lifts))}]
    (ui/card {:emphasis :ring}
      (ui/card-header {}
        [:div (sx :between)
         (ui/card-title {} (if (:plan/shape state) "Shape of your week" (voc/place-name :change-plan)))
         (when-not (:plan/shape state)
           (ui/button {:variant :outline :size :sm :on {:click [[:plan/shape-open]]}} "Shape ›"))])
      (if-let [shape (:plan/shape state)]
        (ui/card-content {} (shape-picker shape))
        (list
         (ui/card-content (sx :stack-sm)
           (week-strip draft)
           (for [[g grp] (map-indexed vector groups)]
             (day-card g grp edit))
           (when (< (count groups) 3)
             [:button (sx :dashed {:type "button" :on {:click [[:plan/add-day]]}}) "+ Add training day"]))
         (ui/card-footer
           ;; sticks above the tab bar, so Save and what it does stay in
           ;; reach while a lift's bells are picked
          {:class ["sticky" "bottom-[calc(4.5rem+env(safe-area-inset-bottom))]" "z-10"
                   "border-t" "bg-card" "py-3"]}
           [:div (sx [:stack-tight :full])
            (if (seq errs)
              [:div (sx :stack-xs {:role "status"})
               [:p (sx :strong-sm) "Fix " (count errs) (if (= 1 (count errs)) " thing" " things") " to save:"]
               (for [msg errs] [:p (sx :error {:replicant/key msg :role nil}) msg])]
              (save-note state draft))
            ;; back was pressed with changes not saved: the editor stayed open
            (when (:plan/unsaved state)
              [:p (sx :strong-sm {:role "status"}) "Not saved yet. Save plan, or Cancel to drop the changes."])
            [:div (sx :inline)
             (ui/button {:variant :ghost :on {:click [[:plan/cancel]]}} "Cancel")
             (ui/button (sx :grow {:size :lg :disabled (boolean (seq errs)) :on {:click [[:plan/save]]}})
                        "Save plan")]]))))))

(defn- fmt-kg [n]
  (str (.toLocaleString n "en-GB") " kg"))

(defn- plan-families
  "The current plan's main exercises, in plan order: what Reps can show."
  [state]
  (vec (distinct (for [{:lift/keys [exercise]} (e/setup-lifts (e/cycle-setup (cycle* state)))]
                   (get-in m/exercises [exercise :exercise/family])))))

(defn monday-of
  "The Monday on or before `date`: the key of the week it falls in."
  [date]
  (e/day->date (e/week-start (e/date->day date))))

;; --- Log ---------------------------------------------------------------------

(def cal-classes
  "Done fills with the chart's Done hue; the rest are outlines."
  {:done    ["bg-[var(--viz-done)]" "text-white" "font-semibold"]
   :partial ["border-2" "border-[var(--viz-done)]" "font-semibold"]
   :open    ["border-2" "border-[var(--viz-done)]" "font-semibold"]
   :planned ["border" "border-[var(--viz-planned)]"]})

(def cal-status
  "Calendar marks and words from vocab, plus their look."
  (into {} (for [[k m] voc/cal-marks] [k (assoc m :class (cal-classes k))])))

(def cal-legend-order voc/cal-legend-order)

(defn- stat-tile [label value sub]
  [:div (sx :tile {:replicant/key label})
   [:div (sx :muted-xs) label]
   [:div (sx :tile-value) value]
   (when sub [:div (sx :muted-xs) sub])])

;; --- Weeks: the plan, its weeks and every earlier plan on one timeline ------

(defn- plans*
  "Every plan, newest first, with its sessions on dates: the current one in
  full (logged and still to come), each earlier one as it was logged.
  :from is the plan's first day, for finding which plan a week belongs to."
  [state]
  (let [today   (today-date state)
        athlete (:athlete state)
        past    (vec (reverse (:athlete/history athlete)))
        sched   (schedule* state)]
    (vec (map-indexed
          (fn [i row]
            (let [{:keys [cycle log]} (if (zero? i)
                                        {:cycle (cycle* state) :log (log* state)}
                                        (nth past (dec i)))
                  sessions (if (zero? i)
                             sched
                             (filterv (complement :projected?)
                                      (e/schedule cycle m/exercises log (or (:ended row) today))))]
              (assoc row :cycle cycle :log log :sessions sessions
                     :from (or (:started row) (:date (first sessions))))))
          (e/plan-timeline m/exercises athlete today)))))

(defn- add-days [date n] (e/day->date (+ n (e/date->day date))))

(defn- in-week? [monday date]
  (<= 0 (- (e/date->day date) (e/date->day monday)) 6))

(defn- plan-of
  "The plan a week belongs to: the current one this week and later, an
  earlier one only for its own past weeks (see e/plan-for-week)."
  [plans this-monday monday]
  (nth plans (e/plan-for-week (mapv #(select-keys % [:started :ended]) plans) this-monday monday)))

(defn- next-session
  "The session Today shows: the first not logged, or half logged. A Partial
  one is finished, not next."
  [sched]
  (first (filter #(#{:planned :open} (ch/session-status %)) sched)))

(defn- plan-days [setup]
  (let [ds (set (mapcat :setup/days (:setup/groups setup)))]
    (str/join " · " (map short-day (filter ds e/weekday-order)))))

(defn- date-range [a b]
  (if (= a b) (ch/fmt-date a) (str (ch/fmt-date a) " – " (ch/fmt-date b))))

(defn- day-month
  "\"7 Dec\": a tile's date, with its weekday under it."
  [date]
  (subs (ch/fmt-date date) 4))

(defn- weekday-short [date] (subs (ch/fmt-date date) 0 3))

(defn- lift-chips
  "Each lift of a plan with its LIGHT and HEAVY bell. On the current plan
  a chip opens Change plan on that lift."
  [setup current?]
  [:div (sx :lift-chips)
   (for [[g {:setup/keys [lifts]}] (map-indexed vector (:setup/groups setup))
         [i {:lift/keys [exercise light-kg heavy-kg]}] (map-indexed vector lifts)
         :let [fam   (get-in m/exercises [exercise :exercise/family])
               label (get-in m/family-index [fam :family/name] (ex-name* exercise))
               ;; light/heavy as plain "16/24": badge boxes squeezed the name out at 360px
               body  (list (fam-icon fam) [:span (sx :chip-name) label]
                           [:span (sx :chip-kg) light-kg "/" heavy-kg])]]
     (if current?
       [:button (sx [:lift-chip :lift-chip-tap]
                    {:type "button" :replicant/key (str g "-" i)
                     :aria-label (str (ex-name* exercise) ": light " light-kg " kg, heavy " heavy-kg " kg. Change")
                     :on {:click [[:plan/edit] [:plan/open [:lift g i]]]}})
        body]
       [:span (sx :lift-chip {:replicant/key (str g "-" i)}) body]))])

(defn- plan-head
  "The plan of the selected week, in two lines and its lifts: the current
  one with Change plan, or an earlier one with a way back to this week."
  [{:keys [setup started ended reason current? from sessions]} sched this-monday]
  (let [{:keys [week weeks]} (e/progress sched)]
    [:div (sx [:panel :panel-plain :stack-tight])
     [:div (sx :between)
      [:div (sx :head-line)
       (cond (not current?) (str "Past plan · " (date-range from (or ended (:date (peek sessions)) from)))
             (seq sched)    (str "Week " week " of " weeks)
             :else          "Your plan")]
      (if current?
        (ui/button {:variant :outline :size :sm :on {:click [[:plan/edit]]}} (voc/place-name :change-plan))
        (ui/button {:variant :outline :size :sm :on {:click [[:week/select this-monday]]}} "This week"))]
     [:div (sx :muted-xs)
      (plan-days setup)
      (cond (not current?) (case reason :changed " · ended: plan changed" :completed " · ended: cycle complete" "")
            started        (str " · since " (day-month started))
            :else          " · starts with your first logged lift")]
     (lift-chips setup current?)]))

(defn- done-vs-plan [cycle log]
  (let [rows  (e/plan-vs-done m/exercises cycle log)
        asked (reduce + (map :planned-kg rows))
        done  (reduce + (map :done-kg rows))]
    (if (pos? asked) (str (js/Math.round (* 100 (/ done asked))) "%") "—")))

(defn- tiles
  "Three numbers for the selected week's plan. The current one: what's
  next, the projected finish, done vs plan. An earlier one: how long it
  ran, its sessions, done vs plan."
  [{:keys [cycle log sessions current? from ended]} today]
  (if current?
    (let [{:keys [done total finish]} (e/progress sessions)
          nxt     (next-session sessions)
          ;; finish if nothing had slipped: the cycle planned from its first session
          planned (when-let [d (:log/date (first log))]
                    (:date (peek (e/schedule cycle m/exercises [] d))))
          slip    (when (and planned finish) (- (e/date->day finish) (e/date->day planned)))]
      [:div (sx :tiles)
       (stat-tile "Next" (if nxt (day-month (:date nxt)) "—")
                  (cond (nil? nxt)              "Cycle done: see Train"
                        (= today (:date nxt))   (str "Today · Day " (:day nxt))
                        :else                   (str (weekday-short (:date nxt)) " · Day " (:day nxt))))
       (stat-tile "Finish" (if finish (day-month finish) "—")
                  (str (some-> finish weekday-short (str " · "))
                       (cond (nil? slip) "if all Done"
                             (pos? slip) (str slip " day" (when (> slip 1) "s") " late")
                             :else       "on schedule")))
       (stat-tile "Done vs plan" (done-vs-plan cycle log)
                  (str done " of " total " sessions"))])
    (let [end      (or ended (:date (peek sessions)) from)
          weeks    (inc (quot (- (e/week-start (e/date->day end)) (e/week-start (e/date->day from))) 7))
          partials (count (filter #(= :partial (ch/session-status %)) sessions))]
      [:div (sx :tiles)
       (stat-tile "Ran" (str weeks (if (= 1 weeks) " week" " weeks")) (date-range from end))
       (stat-tile "Sessions" (str (count sessions))
                  (if (pos? partials) (str partials " Partial") "all Done"))
       (stat-tile "Done vs plan" (done-vs-plan cycle log) "that plan")])))

(defn- cal-cell [by-date today date]
  (let [s      (by-date date)
        status (some-> s ch/session-status)
        day    (subs (or date "") 8)
        flags  (cond-> [] (= date today) (conj :cal-today))]
    (cond
      (nil? date) [:div]
      (nil? s)    [:div (sx (into [:cal-cell :cal-empty] flags)) (str (parse-long day))]
      :else
      [:button (sx (into [:cal-cell] flags)
                   {:class (get-in cal-status [status :class])
                    :aria-label (str (ch/fmt-date date) ", Day " (:day s) ", "
                                     (get-in cal-status [status :label]) ". Show its week")
                    :on {:click [[:week/select date] [:week/reveal]]}})
       [:span (str (parse-long day))]
       [:span (sx :cal-mark) (get-in cal-status [status :mark])]])))

(defn- calendar
  "Every plan's sessions by month, one month at a time: ‹ › step through
  them. A dashed rule marks where a new plan took over; the selected week
  is shaded. Tapping a day selects its week."
  [plans changes today monday picked]
  (let [;; oldest plan first, so the newer one wins a shared day
        by-date (into {} (for [p (rseq plans) s (:sessions p)] [(:date s) s]))
        dates   (sort (keys by-date))
        yms     (if (seq dates) (ch/months (first dates) (last dates)) [(subs today 0 7)])
        ym      (or (some #{picked} yms)
                    ;; the selected week's month: today's when it's in that
                    ;; week, else the month holding most of it (its Thursday)
                    (when (in-week? monday today) (some #{(subs today 0 7)} yms))
                    (some #{(subs (add-days monday 3) 0 7)} yms) (some #{(subs monday 0 7)} yms)
                    (some #{(subs (add-days monday 6) 0 7)} yms) (some #{(subs today 0 7)} yms) (peek yms))
        i       (.indexOf (to-array yms) ym)
        step    (fn [d label aria]
                  (let [to (get yms (+ i d))]
                    (ui/button {:variant :outline :size :icon :aria-label aria :disabled (nil? to)
                                :on {:click [[:cal/month to]]}} label)))]
    [:div (sx :stack-tight)
     [:div (sx :between)
      (step -1 "‹" "Previous month")
      [:div (sx [:strong-sm :text-center] {:aria-live "polite"})
       (ch/month-title ym)
       [:div (sx :muted-xs) "tap a day to pick its week"]]
      (step 1 "›" "Next month")]
     [:div (sx :cal-grid)
      (for [d e/weekday-order]
        [:div (sx :cal-head {:replicant/key (name d)}) (subs (ch/weekday-short d) 0 2)])
      (for [[r row] (map-indexed vector (ch/month-weeks ym))
            :let [change (some (fn [c] (when (some #{(:date c)} row) c)) changes)]]
        (list
         (for [[j date] (map-indexed vector row)]
           [:div (sx (when (and date (in-week? monday date)) :cal-week) {:replicant/key (str ym "-" r "-" j)})
            (cal-cell by-date today date)])
         (when change
           [:div (sx :cal-rule {:replicant/key (str ym "-rule-" r)})
            "New plan · " (str/join " + " (:lifts change))])))]
     [:div (sx :legend)
      (for [k cal-legend-order :let [{:keys [mark label class]} (cal-status k)]]
        [:span (sx :inline {:replicant/key (name k)})
         [:span (sx :legend-key {:class class}) mark] label])
      [:span (sx :inline) [:span (sx [:legend-key :cal-today])] "Today"]]]))

(defn- range-row
  "How much time the chart shows: ‹ and › page by half the span, chips pick
  the span. `prev` and `nxt` are the offsets they go to; nil disables one."
  [rng prev nxt]
  (let [step (fn [to label aria]
               (ui/button {:variant :outline :size :icon :aria-label aria :disabled (nil? to)
                           :on {:click [[:work/offset to]]}} label))]
    [:div (sx :inline {:replicant/key "range"})
     (step prev "‹" "Earlier")
     [:div (sx [:seg-5 :grow] {:role "group" :aria-label "Time shown"})
      (for [[k label] voc/chart-ranges]
        [:button (sx [:seg-btn (when (= k rng) :seg-on)]
                     {:type "button" :replicant/key (name k) :aria-pressed (str (= k rng))
                      :on {:click [[:work/range k]]}})
         label])]
     (step nxt "›" "Later")]))

(defn- chart-card
  "One card for every week of every plan: the work chart, or the month
  calendar in its place. Both pick the selected week."
  [state plans changes today monday]
  (let [athlete  (:athlete state)
        metric   (:work/metric state :kg)
        view     (:week/view state :chart)
        fams     (plan-families state)
        fam      (or (some #{(:work/family state)} fams) (first fams))
        fam-name (get-in m/family-index [fam :family/name])
        ;; the forecast runs two years past today
        until    (e/day->date (+ 730 (e/date->day today)))
        weeks    (case metric
                   :kg   (e/work-weeks m/exercises athlete today until)
                   :min  (e/minute-weeks m/exercises athlete today until)
                   :reps (e/rep-weeks m/exercises athlete today fam until))
        fmt      (case metric
                   :kg   fmt-kg
                   :min  #(str (.toLocaleString % "en-GB") " min")
                   :reps #(str (.toLocaleString % "en-GB") " reps"))
        {:keys [done planned asked effort forecast]} (some #(when (= monday (:start %)) %) weeks)
        change   (some #(when (in-week? monday (:date %)) %) changes)
        other    (some (fn [[k label]] (when (not= k view) [k label])) voc/week-views)
        rng      (or (some #{(:work/range state)} (map first voc/chart-ranges)) (ffirst voc/chart-ranges))
        {:keys [rows monthly? prev] nxt :next} (ch/window weeks today rng (:work/offset state 0))
        fc?      (boolean (some :forecast rows))]
    [:div (sx [:panel :panel-plain :stack-tight])
     [:div (sx :inline)
      (if (= view :chart)
        [:div (sx [:seg :grow] {:role "group" :aria-label "Measure"})
         (for [[k label] voc/measures]
           [:button (sx [:seg-btn (when (= k metric) :seg-on)]
                        {:type "button" :replicant/key (name k) :aria-pressed (str (= k metric))
                         :on {:click [[:work/metric k]]}})
            label])]
        [:div (sx [:grow :strong-sm]) "Every plan, by month"])
      (ui/button {:variant :outline :size :sm :on {:click [[:week/view (first other)]]}}
                 (if (= :month (first other)) "▦ " "▮ ") (second other))]
     (if (= view :month)
       (calendar plans changes today monday (:cal/month state))
       (list
        (when (and (= metric :reps) (> (count fams) 1))
          [:div (sx :pick-row {:role "group" :aria-label "Lift" :replicant/key "fams"})
           (for [f fams]
             (tap {:key f :on? (= f fam) :label (list (fam-icon f) (get-in m/family-index [f :family/name]))}
                  [[:work/family f]]))])
        ;; readout for the selected week: values lead, labels follow
        [:div (sx :muted {:replicant/key "readout" :aria-live "polite"})
         [:span (sx :readout) (fmt (or done 0))] " done"
         (when (pos? (or asked 0)) [:span " of " [:span (sx :readout) (fmt asked)] " planned"])
         (when (pos? (or planned 0)) [:span " · " (fmt planned) " to do"])
         (when (pos? (or forecast 0)) [:span " · forecast " (fmt forecast)])
         (when effort [:span " · effort " effort])
         (when change [:span " · New plan: " (str/join " + " (:lifts change))])]
        (when (seq weeks) (range-row rng prev nxt))
        (if (seq weeks)
          (ch/work-chart rows changes today monday
                         {:fmt    (if (= metric :kg) ch/fmt-tonnes str)
                          :aria   (str (case metric :kg "kg moved" :min "Minutes" :reps (str fam-name " reps"))
                                       (if monthly? " per month" " per week")
                                       ", done and planned, across every plan"
                                       (when fc? ", then a forecast for later plans, one bell up each")
                                       ". Tap " (if monthly? "a month to show its first week" "a week to show it"))
                          :monthly? monthly?
                          :select (fn [start] [[:week/select start] [:week/reveal]])})
          [:p (sx :muted {:replicant/key "empty"}) "Nothing to chart yet. Plan your lifts, then log one."])
        [:div (sx :legend {:replicant/key "legend"})
         [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-done)]"]})] "Done"]
         [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-planned)]"]})] "To do"]
         [:span (sx :inline) [:span (sx :legend-line)] "Plan"]
         (when fc?
           [:span (sx :inline) [:span (sx [:legend-swatch :legend-forecast])] "Forecast"])
         ;; New plan and Today are labelled on the chart itself
         (when (some :effort rows)
           [:span (sx :inline) [:span (sx :legend-dot)] "Effort"])]))]))

(defn- rel-week [this monday]
  (let [k (quot (- (e/date->day monday) (e/date->day this)) 7)]
    (case k
      0  "This week"
      -1 "Last week"
      1  "Next week"
      (if (neg? k) (str (- k) " weeks ago") (str "In " k " weeks")))))

(defn- week-card
  "The selected week, Monday to Sunday: each session of any plan in it,
  logged ones with their results, the rest as planned. ‹ › step a week.
  Named by its dates only: plan weeks slip against calendar weeks, so the
  plan week lives in the header, as Today counts it. The week holding the
  plan's last logged lift (`last-date`) can remove that entry."
  [plans starts this-monday monday today nxt last-date]
  (let [sunday (add-days monday 6)
        rows   (sort-by (comp :date second)
                        (for [p (rseq plans) s (:sessions p) :when (in-week? monday (:date s))]
                          [(:cycle p) s]))
        effort (e/effort-avg (vec (for [p plans en (:log p) :when (in-week? monday (:log/date en))] en)))
        prev   (last (filter #(neg? (compare % monday)) starts))
        nxt-wk (first (filter #(pos? (compare % monday)) starts))
        step   (fn [to label aria]
                 (ui/button {:variant :outline :size :icon :aria-label aria :disabled (nil? to)
                             :on {:click [[:week/select to]]}} label))]
    ;; scroll-mt: a tap on the chart scrolls here, clear of the sticky top bar
    [:div (sx [:panel (if (= monday this-monday) :panel-ring :panel-plain) :stack-tight]
              {:id "week-card" :class ["scroll-mt-20"]})
     [:div (sx :between)
      (step prev "‹" "Previous week")
      [:div (sx [:text-center :grow] {:aria-live "polite"})
       [:div (sx :strong-sm) (ch/fmt-date monday) " – " (ch/fmt-date sunday)]
       [:div (sx :muted-xs)
        (rel-week this-monday monday)
        (when effort (str " · effort " effort))]]
      (step nxt-wk "›" "Next week")]
     (if (seq rows)
       (for [[cyc s] rows]
         [:div (sx :week-session {:replicant/key (str (:date s) "-" (:session s))})
          (session-row cyc today s nxt)])
       [:p (sx :muted) "No sessions this week."])
     (when (and nxt (= monday this-monday) (not (in-week? monday (:date nxt))))
       [:p (sx :muted-xs) "Next: " (ch/fmt-date (:date nxt)) " · Day " (:day nxt) ", the session Train shows."])
     (when (and last-date (in-week? monday last-date))
       [:div {:replicant/key "remove"}
        (ui/button {:variant :outline :size :sm :on {:click [[:remove-last]]}} "Remove last entry")])]))

(defn- earlier-plans
  "Every plan before this one, newest first: Show jumps to its last week."
  [plans]
  (when (> (count plans) 1)
    [:div (sx [:panel :panel-plain :stack-tight])
     [:h3 (sx :h3) (voc/place-name :earlier-plans)]
     (for [[i {:keys [setup from ended sessions]}] (map-indexed vector (rest plans))
           :let [end (or ended (:date (peek sessions)) from)]]
       [:div (sx :between {:replicant/key (str "p" i)})
        [:div (sx :grow)
         [:div (sx :strong-sm) (date-range from end)]
         [:div (sx :muted-xs)
          (str/join " + " (map (comp ex-name* :lift/exercise) (e/setup-lifts setup)))
          " · " (count sessions) (if (= 1 (count sessions)) " session" " sessions")]]
        (ui/button {:variant :outline :size :sm :on {:click [[:plan/cancel] [:week/select end]]}} "Show")])]))

(defn weeks-view
  "Plan and progress on one timeline. The plan of the selected week on top,
  three numbers, the work chart (or month calendar) across every plan, then
  the selected week's sessions. One selected week drives them all; it opens
  on this week. Change plan replaces them with the editor."
  [state]
  (let [today       (today-date state)
        plans       (plans* state)
        this-monday (monday-of today)
        monday      (or (some-> (:week/selected state) monday-of) this-monday)
        plan        (plan-of plans this-monday monday)
        cur         (first plans)
        sched       (:sessions cur)
        changes     (e/plan-changes m/exercises (:athlete state) today)
        ;; ‹ › on the week card stop at the plan's end, not in the forecast
        starts      (mapv :start (e/work-weeks m/exercises (:athlete state) today today))]
    (if (:plan/draft state)
      [:div (sx :stack)
       (plan-editor state)
       (earlier-plans plans)]
      [:div (sx :stack-sm)
       (plan-head plan sched this-monday)
       (tiles plan today)
       (chart-card state plans changes today monday)
       (week-card plans starts this-monday monday today (next-session sched)
                  (:log/date (peek (:log cur))))])))

;; --- Settings ----------------------------------------------------------------

(defn- bell-picker
  "Every bell size as a chip: tap one to have it, tap again to drop it.
  `locked` bells stay on (the plan uses them); `act` gives a size's actions."
  [owned locked act]
  [:fieldset (sx :stack-xs)
   [:legend (sx :strong-sm) "Bells you have"]
   [:div (sx :bell-grid)
    (for [kg (sort (distinct (concat e/bell-sizes owned)))
          :let [lock? (boolean (locked kg))]]
      (check-chip {:key kg :name "bells" :on? (some #{kg} owned) :off? lock?
                   :label (list kg [:span (sx :sr-only) " kg" (when lock? ", in your plan")]
                                (when lock? [:span (sx :chip-sub {:aria-hidden true}) "•"]))}
                  (act kg)))]])

(defn- bells-card [state]
  (let [{:athlete/keys [bells-kg]} (:athlete state)
        used (set (map :track/kg (vals (:cycle/tracks (cycle* state)))))]
    (ui/card {}
      (ui/card-header {}
        (ui/card-title {} (voc/place-name :bells))
        (ui/card-description {} "Tap each bell you have, in kg. The plan editor offers these."))
      (ui/card-content (sx :content-gap)
        (bell-picker bells-kg used
                     (fn [kg] [[:bells/set (if (some #{kg} bells-kg)
                                             (vec (remove #{kg} bells-kg))
                                             (vec (sort (conj bells-kg kg))))]]))
        (field-error state :bells)
        [:p (sx :muted-xs) "• is in your plan: change it in " (voc/place-name :change-plan) " first."]
        (ui/button {:variant :outline :on {:click [[:tab :weeks] [:plan/edit]]}} (voc/place-name :change-plan))))))

(defn- schedule-card [state]
  (let [cycle (cycle* state)
        rests (->> (vals (:cycle/tracks cycle))
                   (filter #(= :fixed-rest (get-in % [:track/timing :timing/type])))
                   (map (juxt :track/exercise #(get-in % [:track/timing :timing/rest-s])))
                   distinct)]
    (when (seq rests)
      (ui/card {}
        (ui/card-header {} (ui/card-title {} "Rest between sets"))
        (ui/card-content (sx :content-gap)
          (for [[ex-id secs] rests]
            (ui/label {:replicant/key (str ex-id)}
              (:exercise/name (m/exercises ex-id))
              (ui/select {:on {:change [[:set-rest ex-id :event/target.value]]}}
                (for [s rest-options]
                  [:option {:value (str s) :selected (= s secs)} (str s " s")])))))))))

(defn- timer-card [state]
  (ui/card {}
    (ui/card-header {} (ui/card-title {} "Timer signals"))
    (ui/card-content (sx :stack-sm)
      (for [[k label] prefs]
        [:label (sx :check-row {:replicant/key (name k)})
         [:input (sx :checkbox {:checked (boolean (get-in state [:athlete :athlete/prefs k]))
                                :on {:change [[:toggle-pref k]]}})]
         label]))))

(defn- theme-card [state]
  (let [cur (get-in state [:athlete :athlete/prefs :theme] :dark)]
    (ui/card {}
      (ui/card-header {} (ui/card-title {} "Theme"))
      (ui/card-content {}
        [:div (sx :seg {:role "group" :aria-label "Theme"})
         (for [[k label] voc/themes]
           [:button (sx [:seg-btn (when (= k cur) :seg-on)]
                        {:type "button" :replicant/key (name k) :aria-pressed (str (= k cur))
                         :on {:click [[:set-theme k]]}})
            label])]))))

(defn- folded [title & body]
  (into [:details (sx :details)] (cons [:summary (sx :summary-el) title] body)))

(defn settings-view [state]
  [:div (sx :stack)
   [:h2 (sx :h2) "Settings"]
   (bells-card state)
   (schedule-card state)
   (timer-card state)
   (theme-card state)
   ;; set once at start by app/request-persist!: true, false, or absent
   ;; where the browser can't be asked (plain http)
   [:p (sx :muted {:role "status"})
    (case (:storage/persisted state)
      true  "Your data is kept on this phone even when it runs low on space."
      false "This phone may clear your data when it runs low on space. Copy a backup now and then."
      "Your data isn't protected from clean-ups on this address. Open the app from https://gym.local, or copy a backup.")]
   (folded (voc/place-name :backup)
     [:div (sx :content-gap)
      [:p (sx :muted) "Your data lives on this phone only. Back up to save a file to Drive, email or anywhere your phone can share to."]
      [:div (sx :inline)
       (ui/button {:size :lg :on {:click [[:backup/share]]}} (:button voc/backup-nudge))
       (ui/button {:variant :outline :size :lg :on {:click [[:backup/copy]]}} "Copy text")]
      [:p (sx :muted-xs) (if-let [d (:backup/last state)]
                           (str "Last backup " (ch/fmt-date d) ".")
                           "No backup made on this phone yet.")]
      (ui/textarea {:readonly true :rows 4 :value (pr-str (:athlete state))})
      (ui/label {} "Restore: choose a backup file"
                (ui/input {:type "file" :accept "application/json,.json,text/plain,.txt,.edn"
                           :on {:change [[:import-file :event/target]]}}))
      (ui/label {} "or paste a backup"
                (ui/textarea (merge {:rows 3 :value (:import/draft state "")
                                     :on {:input [[:import/draft :event/target.value]]}}
                                    (error-attrs state :import))))
      (field-error state :import)
      (ui/button {:size :lg :disabled (str/blank? (:import/draft state))
                  :on {:click [[:import]]}}
                 "Restore")])
   (when-let [raw (:unreadable state)]
     (folded (voc/place-name :unreadable)
       [:div (sx :content-gap)
        [:p (sx :muted) "This was saved on this phone but couldn't be read. Copy it before it's overwritten."]
        (ui/textarea {:readonly true :rows 4 :value raw})]))
   (folded "Keyboard shortcuts"
     [:div (sx :stack-sm)
      (for [[k what] shortcuts]
        [:div (sx :between {:replicant/key k}) [:span (sx :body) what] [:kbd (sx :kbd) k]])])
   (ui/button {:variant :destructive :size :lg :on {:click [[:reset]]}} "Reset everything")
   [:p (sx :muted-xs) "Version " (:build state)]])

;; --- Toast (rules 3 and 6) ---------------------------------------------------

;; MWG persistent-toast-notifications: screen readers hear the toast's text,
;; plus "Actions available" when it offers Undo, but not the buttons' names.
;; document.ariaNotify (Chrome 141+) says it once, as the toast appears;
;; elsewhere a live region that is in the page from the start carries it.
(def ^:private aria-notify? (fn? (.-ariaNotify js/document)))

(defn- notify-toast! [{:replicant/keys [^js node]}]
  (.ariaNotify js/document (.getAttribute node "data-speech")))

(defn toast-view [{:keys [toast undo]}]
  (let [undo?  (and (:undo? toast) (seq undo))
        speech (when toast (str (:text toast) (when undo? " Actions available.")))]
    [:div (sx :toast)
     (when-not aria-notify? [:p (sx :toast-live) speech])
     (when toast
       ;; keyed by the toast's start, so each new toast is a new element and is
       ;; announced once; app/tick! keeps it while it has focus or the mouse
       [:div (sx :toast-card (cond-> {:replicant/key (:until toast) :data-toast true :data-speech speech}
                               aria-notify? (assoc :replicant/on-mount notify-toast!)))
        [:span (sx :toast-text) (:text toast)]
        (when undo?
          (ui/button {:variant :outline :size :sm :on {:click [[:undo]]}} "Undo"))
        (ui/button {:variant :ghost :size :sm :aria-label "Dismiss" :on {:click [[:toast/dismiss]]}} "✕")])]))

;; --- Shell -------------------------------------------------------------------

;; --- Guide -------------------------------------------------------------------
;; Text lives in winterval.guide; keep it current with every visible change.

(defn guide-view
  "Quick start first, for someone mid-workout; the full guide and the
  keyboard shortcuts are folded below it."
  [_state]
  [:div (sx :stack)
   [:h2 (sx :h2) "Quick start"]
   [:ol (sx :quick-list)
    (for [[i line] (map-indexed vector guide/quickstart)]
      [:li (sx :quick-item {:replicant/key (str i)})
       [:span (sx :quick-num) (str (inc i))] [:span line]])]
   (ui/button {:size :lg :on {:click [[:tab :today]]}} "Go to Train")
   (folded "Full guide"
     [:div (sx :stack)
      (for [{:keys [id title items tab]} guide/sections]
        [:section (sx :stack-tight {:replicant/key (name id)})
         [:div (sx :between)
          [:h3 (sx :h3) title]
          (when tab
            (ui/button {:variant :outline :size :sm :on {:click [[:tab tab]]}} "Open"))]
         [:ul (sx :guide-list)
          (for [[i item] (map-indexed vector items)]
            [:li {:replicant/key (str i)} item])]])])
   (folded "Keyboard shortcuts"
     [:p (sx :muted) guide/shortcut-intro]
     [:dl (sx :stack-tight)
      (for [[k what] shortcuts]
        [:div (sx :between {:replicant/key k})
         [:dt [:kbd (sx :kbd) k]] [:dd (sx :muted) what]])])])

(defn- welcome-view
  "First run: three steps, each a few taps, then a plan built from them.
  Everything here can be changed later in Settings and Change plan. Each
  step is a form whose submit is Next, its choices native checkboxes in a
  fieldset; focus moves to the step's heading (Modern Web Guidance, forms:
  multi-page forms)."
  [{{:keys [step bells fams days]} :welcome undo :undo}]
  (let [[title lead legend body ready?]
        (case step
          0 ["Your kettlebells"
             "Tap each bell you have. Pick at least two: a lighter and a heavier one."
             nil
             (bell-picker bells #{} (fn [kg] [[:welcome/bell kg]]))
             (>= (count bells) 2)]
          1 ["What to train"
             "Pick 1 to 3 lifts. You do them together on each training day."
             "Lifts"
             [:div (sx :welcome-lifts)
              (for [{:family/keys [id name]} m/families
                    :let [on? (some #{id} fams)]]
                (check-chip {:key id :name "lifts" :on? on? :off? (and (= 3 (count fams)) (not on?))
                             :label [:span (sx :inline) (fam-icon id) name]}
                            [[:welcome/fam id]]))]
             (seq fams)]
          2 ["Your training days"
             "Pick any two weekdays. Each lift goes heavy on one and light on the other."
             "Training days"
             [:div (sx :chips)
              (for [[wd nm] weekdays]
                (check-chip {:key (name wd) :name "days" :on? (some #{wd} days)
                             :label (list (subs nm 0 3) [:span (sx :sr-only) (subs nm 3)])}
                            [[:welcome/day wd]]))]
             (= 2 (count days))])
        next-actions (if (= 2 step) [[:welcome/done]] [[:welcome/step (inc step)]])]
    [:main (sx [:shell :shell-page])
     [:header (sx :nav-bar)
      [:h1 (sx :screen-title) "Welcome"]
      ;; after Reset everything: the way back, here where the welcome
      ;; replaces the screens that hold ↶
      (when (seq undo)
        (ui/button {:variant :outline :on {:click [[:undo] [:welcome/skip]]}} "↶ Undo reset"))]
     [:div (sx :stack-xs)
      [:label (sx :muted-xs {:for "welcome-progress"}) (str "Step " (inc step) " of 3")]
      [:progress (sx :welcome-progress {:id "welcome-progress" :value (inc step) :max 3})]]
     [:form (sx [:panel :panel-plain :stack-tight] {:replicant/key (str "step-" step) :on {:submit next-actions}})
      [:h2 (sx [:head-line :focus-target] {:tabindex -1 :replicant/on-mount (fn [{:replicant/keys [node]}] (.focus node))})
       title]
      [:p (sx :muted) lead]
      (if legend
        [:fieldset (sx :stack-xs) [:legend (sx :sr-only) legend] body]
        body)
      [:div (sx :welcome-nav)
       (if (zero? step)
         (ui/button {:type "button" :variant :ghost :on {:click [[:welcome/skip]]}} "Skip: try a sample plan")
         (ui/button {:type "button" :variant :outline :on {:click [[:welcome/step (dec step)]]}} "Back"))
       (ui/button {:type "submit" :disabled (not ready?)} (if (= 2 step) "Start training" "Next"))]]
     [:p (sx :muted-xs) "You can change all of this later: bells in " (voc/path :settings :bells)
      ", lifts and days in " (voc/path :weeks :change-plan) "."]]))

(declare app-main)

(defn app [state]
  (if (:welcome state)
    (welcome-view state)
    (app-main state)))

(defn- app-main [state]
  ;; Today clears only the tab bar, so a lift fits one screen without
  ;; scrolling; a toast may cover the bottom of it for a moment
  [:main (sx [:shell (if (= :today (:tab state)) :shell-today :shell-page)])
   ;; top: where you are, plus undo and help. Undo is always there (disabled
   ;; when there's nothing to take back) so the bar never shifts.
   [:header (sx :nav-bar)
    [:h1 (sx :screen-title)
     (or (some (fn [[k label]] (when (= k (:tab state)) label)) tabs) "Guide")]
    [:div (sx :inline)
     ;; rule 6: undo stays reachable after the toast is gone
     (ui/button {:variant :outline :size :icon :aria-label "Undo last change" :title "Undo"
                 :disabled (empty? (:undo state)) :on {:click [[:undo]]}}
                "↶")
     (ui/button {:variant (if (= :guide (:tab state)) :secondary :outline) :size :icon
                 :aria-label "Guide" :title "Guide" :on {:click [[:tab :guide]]}}
                "?")]]
   (case (:tab state)
     :today    (today-view state)
     :weeks    (weeks-view state)
     :settings (settings-view state)
     :guide    (guide-view state))
   (toast-view state)
   ;; bottom: the tabs, where a thumb reaches one-handed
   [:div (sx :tab-bar)
    [:div (sx :tab-bar-inner)
     (ui/tabs-list {}
       (for [[k label] tabs]
         (ui/tab-trigger {:replicant/key (name k) :active? (= k (:tab state))
                          :href (nav/href k) :on {:click [[:tab k]]}}
                         label)))]]])
