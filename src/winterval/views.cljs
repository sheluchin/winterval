(ns winterval.views
  "Pure state -> hiccup. Events are data, handled in winterval.app/handle.
  Layout and typography live in `styles`; components in winterval.ui/recipes.

  Shneiderman's eight golden rules, and where each is handled:
    1 consistency       one `outcomes` map drives every Done/Partial button
                        and badge; one recipe per component
    2 shortcuts         keyboard keys (`shortcuts`), ?tab= links + manifest
                        shortcuts, Today opens by default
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
            [winterval.model :as m]
            [winterval.guide :as guide]
            [winterval.icons :as icons]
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
   ;; the running lift over everything, tab bar (z-20) included, under
   ;; toasts (z-30): no scrolling, panning or zooming; taps still work
   :focus       {:class ["fixed" "inset-0" "z-[25]" "grid" "content-center" "gap-2" "overflow-hidden"
                         "overscroll-none" "touch-none" "bg-background" "p-4"]}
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
   :log-row     {:class ["flex" "items-center" "justify-between" "gap-3" "border-b" "px-5" "py-4"
                         "last:border-b-0"]}
   :error       {:role "alert" :class ["text-base" "font-medium" "text-destructive"]}
   :check-row   {:class ["flex" "min-h-11" "items-center" "gap-3" "text-base" "font-medium"]}
   :checkbox    {:type "checkbox" :class ["size-6" "accent-current"]}
   :details     {:class ["rounded-xl" "border" "bg-card" "px-5" "py-4"]}
   :summary-el  {:class ["flex" "min-h-11" "cursor-pointer" "items-center" "font-semibold"]}
   :kbd         {:class ["rounded" "border" "bg-muted" "px-1.5" "py-0.5" "font-mono" "text-sm"]}
   ;; sits just above the bottom tab bar
   :toast       {:role "status" :aria-live "polite"
                 :class ["fixed" "inset-x-0" "bottom-[calc(4.5rem+env(safe-area-inset-bottom))]" "z-30"
                         "mx-auto" "max-w-xl" "px-4" "pb-2"]}
   :toast-card  {:class ["flex" "items-center" "gap-3" "rounded-xl" "border" "bg-popover" "p-3" "pl-4"
                         "text-base" "text-popover-foreground" "shadow-lg"]}
   :toast-text  {:class ["flex-1"]}
   :h3          {:class ["text-xl" "font-semibold"]}
   :guide-list  {:class ["grid" "list-disc" "gap-3" "pl-5" "text-base" "leading-relaxed"]}
   :quick-list  {:class ["grid" "gap-2"]}
   :quick-item  {:class ["flex" "items-center" "gap-4" "rounded-xl" "border" "bg-card" "px-4" "py-3"
                         "text-lg" "font-medium" "leading-snug"]}
   :quick-num   {:class ["flex" "size-9" "shrink-0" "items-center" "justify-center" "rounded-full"
                         "bg-secondary" "text-lg" "font-semibold" "tabular-nums"]}
   :week-list   {:class ["grid" "rounded-xl" "border"]}
   :week-row    {:class ["grid" "grid-cols-[minmax(0,1fr)]" "gap-1.5" "border-b" "px-3" "py-2.5" "last:border-b-0"]}
   ;; role | lift | bell: badges line up, so HEAVY and LIGHT trading places reads at a glance
   :week-lift   {:class ["grid" "grid-cols-[4.5rem_minmax(0,1fr)_auto]" "items-center" "gap-2" "text-base"]}
   :week-kg     {:class ["whitespace-nowrap" "font-medium" "tabular-nums"]}
   :week-rest   {:class ["text-muted-foreground"]}
   :week-day    {:class ["pt-0.5" "text-base" "font-semibold"]}
   :week-tap    {:class ["min-h-11" "w-full" "cursor-pointer" "rounded-md" "text-left"
                         "hover:bg-muted" "focus-visible:outline-2" "focus-visible:outline-ring"]}
   ;; ! beats the button recipe's whitespace-nowrap and centring: long labels wrap
   :choice      {:class ["h-auto" "min-h-11" "justify-start!" "whitespace-normal!" "py-2" "text-left"]}
   :lift-edit   {:class ["grid" "gap-3" "rounded-lg" "bg-muted" "p-3"]}
   :two-col     {:class ["grid" "grid-cols-2" "gap-3"]}
   :stepper-value {:class ["w-10" "text-center" "text-2xl" "font-semibold"]}
   :timeline    {:class ["ml-1.5" "grid" "gap-5" "border-l" "border-border" "pl-5"]}
   :timeline-item {:class ["relative"]}
   :timeline-dot {:class ["absolute" "-left-[27px]" "top-1" "size-3" "rounded-full" "border-2"
                          "border-background"]}
   :timeline-dot-now  {:class ["bg-ring"]}
   :timeline-dot-past {:class ["bg-muted-foreground"]}
   :tiles       {:class ["grid" "grid-cols-3" "gap-3"]}
   :tile        {:class ["grid" "content-start" "gap-1" "rounded-xl" "border" "bg-card" "p-3"]}
   :tile-value  {:class ["text-xl" "font-semibold" "leading-tight"]}
   :cal-grid    {:class ["grid" "grid-cols-7" "gap-0.5" "text-center"]}
   :cal-head    {:class ["py-1" "text-sm" "text-muted-foreground"]}
   :cal-cell    {:class ["flex" "h-12" "w-full" "flex-col" "items-center" "justify-center" "rounded-md"
                         "text-base" "leading-none" "tabular-nums"]}
   :cal-empty   {:class ["text-muted-foreground"]}
   :cal-mark    {:class ["mt-0.5" "text-sm" "leading-none"]}
   :cal-today   {:class ["ring-2" "ring-ring"]}
   :cal-selected {:class ["outline-2" "outline-offset-2" "outline-foreground"]}
   :legend      {:class ["flex" "flex-wrap" "items-center" "gap-x-4" "gap-y-1" "text-sm"
                         "text-muted-foreground"]}
   :legend-key  {:class ["inline-flex" "size-6" "items-center" "justify-center" "rounded" "text-xs"]}
   :legend-swatch {:class ["inline-block" "size-3" "rounded-sm"]}
   :legend-rule {:class ["inline-block" "h-3.5" "w-0" "border-l-2"]}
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
   :tap-off     {:class ["border-transparent" "bg-muted" "text-muted-foreground" "opacity-60"]}
   :seg         {:class ["grid" "grid-cols-3" "gap-1" "rounded-lg" "bg-muted" "p-1"]}
   :seg-btn     {:class ["min-h-11" "rounded-md" "text-base" "font-medium" "text-muted-foreground"]}
   :seg-on      {:class ["bg-background" "text-foreground" "shadow-sm"]}
   ;; ten numbers across a phone: narrow cells, still 44px tall
   :effort      {:class ["grid" "grid-cols-10" "gap-0.5" "rounded-lg" "bg-muted" "p-1"]}
   :effort-btn  {:class ["px-0" "text-sm" "tabular-nums"]}
   :layout      {:class ["grid" "gap-2" "rounded-xl" "border" "bg-card" "p-3" "text-left" "hover:bg-muted"]}
   :layout-on   {:class ["border-pick" "ring-2" "ring-pick"]}
   :full        {:class ["w-full"]}
   :grow        {:class ["min-w-0" "flex-1"]}
   :content-gap {:class ["grid" "gap-5"]}})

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

(defn- field-error [state k]
  (when-let [msg (get-in state [:errors k])] [:p (sx :error) msg]))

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
                     {:type "button" :replicant/key (str n) :aria-pressed (= n picked)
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
            "No heavier bell in your list. Add one in Settings, or keep going at these weights.")))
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
               [:p (sx :body) "New here? 7 quick steps."]
               (ui/button {:variant :outline :size :sm :on {:click [[:tab :guide]]}} "Quick start"))))
         (when-let [due (e/backup-due (:athlete state) (:backup/last state) (today-date state))]
           [:div (sx :between {:role "status"})
            [:p (sx :muted-xs)
             (if (= :never due)
               (:never voc/backup-nudge)
               (str/replace (:ago voc/backup-nudge) "{n}" (str due)))]
            (ui/button {:variant :outline :size :sm :on {:click [[:backup/share]]}}
                       (:button voc/backup-nudge))])
         ;; kept to two short lines, so a lift fits one screen under it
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
                              {:type "button" :replicant/key (name id) :aria-pressed (= id cur)
                               :on {:click [[:today/lift id]]}})
                  (when entry (str (:mark (outcomes (:log/outcome entry))) " "))
                  (fam-icon (:exercise/family (m/exercises (:track/exercise track))))
                  (ex-name track)])])
            (slot-card state session s)
            (when (and (:entry s) nxt)
              (ui/button (sx :full {:size :lg :replicant/key "next"
                                    :on {:click [[:today/lift (:track/id (:track nxt))]]}})
                         "Next: " (ex-name (:track nxt)) " ›"))))
         ;; while a lift's timer runs, its card fills the screen and nothing
         ;; scrolls, so a stray touch on a phone put down can't move it away
         (when-let [s (some #(when (= (get-in state [:timer :track]) (:track/id (:track %))) %) slots)]
           [:div (sx :focus {:role "dialog" :aria-modal "true"
                             :aria-label (str (ex-name (:track s)) " timer")})
            [:p (sx :muted) "Week " week " · Day " (:day/label day)]
            (slot-card state session s)])]))))

;; --- Plan --------------------------------------------------------------------

(defn today-date
  "Local YYYY-MM-DD for the state's clock."
  [state]
  (.toLocaleDateString (js/Date. (:now state)) "en-CA"))

(defn schedule* [state]
  (e/schedule (cycle* state) m/exercises (log* state) (today-date state)))

(defn- session-row
  "One dated session in the timeline: logged lifts carry their outcome."
  [cyc today s]
  [:div (sx :stack-tight {:replicant/key (str "s" (:session s))})
   [:div (sx :between)
    [:div (sx :strong-sm) (ch/fmt-date (:date s)) " · Day " (:day s)]
    (when (= today (:date s)) (ui/badge {} "Today"))]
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

(defn- lift-line [{:lift/keys [exercise light-kg heavy-kg]}]
  [:div (sx :plan-line {:replicant/key (name exercise)})
   [:span (sx :strong-sm) (lift-icon exercise) (ex-name* exercise)]
   [:span (sx :num) light-kg " / " heavy-kg " kg"]])


(defn- week-head [weekday text]
  [:div [:span (sx :week-day) (subs (weekday-name weekday) 0 3)]
   [:span (sx :muted) " · " text]])

(defn- week-list
  "The setup Monday to Sunday: which training day falls on each weekday, and
  each lift's role and bell there. The swap between a day's two weekdays
  shows as HEAVY and LIGHT trading places."
  [setup]
  [:ol (sx :week-list {:aria-label "Your week"})
   (for [{:keys [weekday sessions]} (e/week-plan setup)]
     [:li (sx (cond-> [:week-row] (empty? sessions) (conj :week-rest)) {:replicant/key (name weekday)})
      (if (empty? sessions)
        (week-head weekday "Rest")
        (for [{:keys [label lifts]} sessions]
          [:div (sx :stack-xs {:replicant/key label})
           (week-head weekday (str "Day " label))
           (for [{:keys [exercise role kg]} lifts]
             [:div (sx :week-lift {:replicant/key (name exercise)})
              [:span (role-badge role)]
              [:span (lift-icon exercise) (ex-name* exercise)]
              [:span (sx :week-kg) kg " kg"]])]))])])

(defn- current-plan-card [{:keys [setup started]}]
  (ui/card {}
    (ui/card-header {}
      [:div (sx :between)
       (ui/card-title {} "Your plan")
       (ui/button {:variant :outline :size :sm :on {:click [[:plan/edit]]}} "Change plan")]
      (ui/card-description {}
        (if started (str "Started " (ch/fmt-date started)) "Starts with your first logged lift")))
    (ui/card-content (sx :stack-sm)
      (week-list setup))))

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
                  {:type "button" :replicant/key (name wd) :aria-pressed (boolean mine?)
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
               {:type "button" :replicant/key (str key) :aria-pressed (boolean on?) :disabled (boolean off?)
                :aria-label aria :on {:click actions}})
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
                   {:type "button" :replicant/key (str n) :aria-pressed (= n value)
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
                   {:type "button" :replicant/key (str i) :aria-pressed on?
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
         (ui/card-title {} (if (:plan/shape state) "Shape of your week" "Change plan"))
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
         (ui/card-footer (sx :stack-sm)
           (if (seq errs)
             [:div (sx :stack-xs {:role "status"})
              [:p (sx :strong-sm) "Fix " (count errs) (if (= 1 (count errs)) " thing" " things") " to save:"]
              (for [msg errs] [:p (sx :error {:replicant/key msg :role nil}) msg])]
             (save-note state draft))
           (ui/button (sx :full {:size :lg :disabled (boolean (seq errs)) :on {:click [[:plan/save]]}})
             "Save plan")
           (ui/button (sx :full {:variant :ghost :on {:click [[:plan/cancel]]}}) "Cancel")))))))

(defn- date-y [d] (str (ch/fmt-date d) " " (subs d 0 4)))

(defn- past-log [cyc log]
  (folded (str "Logged lifts (" (count log) ")")
    [:div (sx :stack-tight)
     (for [[i {:log/keys [date track rx outcome sets note effort actual]}] (map-indexed vector log)
           :let [t (e/track cyc track) did (did-rx rx actual)]]
       [:div {:replicant/key (str i)}
        [:div (sx :plan-line)
         [:span (sx :muted-xs) date " · " (:exercise/name (m/exercises (:rx/exercise did))) " " (name (:track/role t))]
         [:span (sx :inline) [:span (sx :num) (e/fmt-rx did)]
          (when sets [:span (sx :muted-xs) (sets-label sets)])
          (outcome-badge outcome)]]
        (plan-line rx actual)
        (note-line note effort)])]))

(defn- plan-history
  "Rule 8: every plan, newest first, so changing plans never loses the record."
  [state]
  (let [rows    (e/plan-timeline m/exercises (:athlete state) (today-date state))
        history (rseq (vec (get-in state [:athlete :athlete/history] [])))]
    [:div (sx :stack-sm)
     [:h3 (sx :h3) "Plan history"]
     (when (= 1 (count rows))
       [:p (sx :muted) "Earlier plans appear here when you change your plan or finish a cycle."])
     [:ol (sx :timeline)
      (for [[i {:keys [setup started ended current? reason sessions]}] (map-indexed vector rows)
            :let [past (when-not current? (nth history (dec i)))]]
        [:li (sx :timeline-item {:replicant/key (str "p" i)})
         [:span (sx [:timeline-dot (if current? :timeline-dot-now :timeline-dot-past)])]
         [:div (sx :stack-tight)
          [:div (sx :between)
           [:div (sx :strong-sm)
            (cond current? "Now"
                  (= started ended) (date-y started)
                  started  (str (date-y started) " – " (date-y ended))
                  :else    (str "Ended " (date-y ended)))]
           [:span (sx :muted-xs)
            (str sessions " session" (when (not= 1 sessions) "s")
                 (case reason :completed " · completed" :changed " · changed" ""))]]
          (map lift-line (e/setup-lifts setup))
          (when (and past (seq (:log past))) (past-log (:cycle past) (:log past)))]])]]))

(defn- fmt-kg [n]
  (str (.toLocaleString n "en-GB") " kg"))

(defn- plan-families
  "The current plan's main exercises, in plan order: what Reps can show."
  [state]
  (vec (distinct (for [{:lift/keys [exercise]} (e/setup-lifts (e/cycle-setup (cycle* state)))]
                   (get-in m/exercises [exercise :exercise/family])))))

(defn- work-card
  "Every weekly measure in one chart, on one time axis across every plan:
  weight moved, minutes lifting, or reps of one main exercise; done and
  still planned, where each new plan took over, and today. One week stays
  selected across measures; tap a week for its numbers."
  [state]
  (let [today    (today-date state)
        athlete  (:athlete state)
        metric   (:work/metric state :kg)
        fams     (plan-families state)
        fam      (or (some #{(:work/family state)} fams) (first fams))
        fam-name (get-in m/family-index [fam :family/name])
        weeks    (case metric
                   :kg   (e/work-weeks m/exercises athlete today)
                   :min  (e/minute-weeks m/exercises athlete today)
                   :reps (e/rep-weeks m/exercises athlete today fam))
        fmt      (case metric
                   :kg   fmt-kg
                   :min  #(str (.toLocaleString % "en-GB") " min")
                   :reps #(str (.toLocaleString % "en-GB") " reps"))
        changes  (e/plan-changes m/exercises athlete today)
        this-wk  (e/day->date (e/week-start (e/date->day today)))
        selected (or (:work/week state) this-wk)
        {:keys [done planned asked]} (some #(when (= selected (:start %)) %) weeks)
        change   (some #(when (= selected (e/day->date (e/week-start (e/date->day (:date %))))) %)
                       changes)]
    (when (seq weeks)
      (ui/card {}
        (ui/card-header {}
          (ui/card-title {} "Work per week")
          (ui/card-description {}
            (case metric
              :kg   "kg moved per week, every plan"
              :min  "Minutes lifting per week, estimated from each lift's timing"
              :reps (str fam-name " reps per week, any variation"))))
        (ui/card-content (sx :stack-sm)
          [:div (sx :seg {:role "group" :aria-label "Measure"})
           (for [[k label] [[:kg "Weight"] [:min "Minutes"] [:reps "Reps"]]]
             [:button (sx [:seg-btn (when (= k metric) :seg-on)]
                          {:type "button" :replicant/key (name k) :aria-pressed (= k metric)
                           :on {:click [[:work/metric k]]}})
              label])]
          (when (and (= metric :reps) (> (count fams) 1))
            [:div (sx :pick-row {:role "group" :aria-label "Lift"})
             (for [f fams]
               (tap {:key f :on? (= f fam) :label (list (fam-icon f) (get-in m/family-index [f :family/name]))}
                    [[:work/family f]]))])
          ;; readout for the selected week: values lead, labels follow
          [:div (sx :stack-xs)
           [:div (sx :strong-sm) "Week of " (ch/fmt-date selected)]
           [:div (sx :muted)
            [:span (sx :readout) (fmt (or done 0))] " done"
            (when (pos? (or asked 0)) [:span " of " [:span (sx :readout) (fmt asked)] " planned"])
            (when (pos? (or planned 0)) [:span " · " (fmt planned) " still to do"])]
           (when change
             [:div (sx :muted) "New plan: " (str/join " + " (:lifts change))])]
          (ch/work-chart weeks changes today selected
                         {:fmt  (if (= metric :kg) ch/fmt-tonnes str)
                          :aria (str (case metric :kg "kg moved" :min "Minutes" :reps (str fam-name " reps"))
                                     " per week, done and planned, across every plan")})
          [:div (sx :legend)
           [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-done)]"]})] "Done"]
           [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-planned)]"]})] "Still to do"]
           [:span (sx :inline) [:span (sx :legend-line)] "Plan"]
           [:span (sx :inline) [:span (sx :legend-rule {:class ["border-dashed" "border-foreground"]})] "New plan"]
           [:span (sx :inline) [:span (sx :legend-rule {:class ["border-ring"]})] "Today"]])))))

(defn- monday-of [date] (e/day->date (e/week-start (e/date->day date))))

(defn- sessions-carousel
  "This plan's sessions one week at a time: on top, its work per calendar
  week (the same chart as Progress › Charts); under it, ‹ › step through
  the plan's weeks, opening on this week. Tapping a bar opens the week
  whose first session falls in it."
  [state cyc sched cur today weeks]
  (let [ws       (mapv key weeks)
        picked   (:plan/week state)
        w        (or (some #{picked} ws) (some #{cur} ws) (first ws))
        i        (.indexOf (to-array ws) w)
        sessions (val (nth weeks i))
        ;; chart weeks are calendar weeks; each plan week sits in its first session's
        to-week  (into {} (for [[wk ss] (rseq weeks)] [(monday-of (:date (first ss))) wk]))
        step     (fn [d label aria]
                   (let [to (get ws (+ i d))]
                     (ui/button {:variant :outline :size :icon :aria-label aria :disabled (nil? to)
                                 :on {:click [[:plan/week to]]}} label)))]
    (list
     (ui/card {:replicant/key "chart"}
       (ui/card-content (sx :stack-sm)
         [:div (sx :muted-xs) "kg moved per week in this plan · tap a week to open it"]
         (ch/work-chart (let [from (monday-of (:date (first sched)))
                              to   (monday-of (:date (peek sched)))]
                          (filterv #(<= (compare from (:start %)) 0 (compare to (:start %)))
                                   (e/work-weeks m/exercises (:athlete state) today)))
                        [] today
                        (monday-of (:date (first sessions)))
                        {:fmt ch/fmt-tonnes :aria "kg moved per week in this plan, done and planned"
                         :select (fn [start] (when-let [wk (to-week start)] [[:plan/week wk]]))})))
     (ui/card {:replicant/key "week" :emphasis (if (= w cur) :ring :none)}
       (ui/card-header {}
         [:div (sx :between)
          (step -1 "‹" "Previous week")
          [:div (sx [:text-center] {:aria-live "polite"})
           (ui/card-title {} "Week " w)
           [:div (sx :muted-xs) (ch/fmt-date (:date (first sessions)))
            (when (= w cur) " · this week")]]
          (step 1 "›" "Next week")])
       (ui/card-content (sx :stack-sm)
         (for [s sessions] (session-row cyc today s))))
     [:p (sx :muted-xs {:replicant/key "intro"})
      "Dates follow your training days. Logged lifts show their result; "
      "the rest assume Done, and a Partial lift pushes them back."])))

(defn section
  "The section of `tab`'s page on screen: the one picked, else the first.
  The plan editor always shows on Plan's first section."
  [state tab]
  (let [ks (map first (voc/page-sections tab))
        k  (get-in state [:section tab])]
    (cond (and (= tab :plan) (:plan/draft state)) (first ks)
          (some #{k} ks)                          k
          :else                                   (first ks))))

(defn- section-bar
  "Under a page title: the page's sections, one on screen at a time, so the
  page itself rarely scrolls. The tab bar picks pages; this picks within one."
  [state tab]
  (let [cur (section state tab)]
    [:div (sx :sections {:role "group" :aria-label "Sections"})
     (for [[k label] (voc/page-sections tab)]
       [:button (sx [:seg-btn :section-btn (when (= k cur) :seg-on)]
                    {:type "button" :replicant/key (name k) :aria-pressed (= k cur)
                     :on {:click [[:section tab k]]}})
        label])]))

(defn plan-view [state]
  (let [cyc        (cycle* state)
        today      (today-date state)
        sched      (schedule* state)
        cur        (:week (e/progress sched))
        weeks      (vec (sort-by key (group-by :week sched)))]
    [:div (sx :stack)
     [:h2 (sx :h2) "Plan"]
     (section-bar state :plan)
     (case (section state :plan)
       :plan     (if (:plan/draft state)
                   (plan-editor state)
                   (current-plan-card (first (e/plan-timeline m/exercises (:athlete state) today))))
       :past     (plan-history state)
       :sessions (if (seq weeks)
                   (sessions-carousel state cyc sched cur today weeks)
                   [:p (sx :muted) "This cycle's plan is finished. See Today to move up a bell."]))]))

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

(defn- stat-tiles [sched log cyc]
  (let [{:keys [done total week weeks finish]} (e/progress sched)
        ;; finish if nothing had slipped: the cycle planned from its first session
        planned (when-let [d (:log/date (first log))]
                  (:date (peek (e/schedule cyc m/exercises [] d))))
        slip    (when (and planned finish) (- (e/date->day finish) (e/date->day planned)))]
    [:div (sx :tiles)
     (stat-tile "Week" (str week " of " weeks) nil)
     (stat-tile "Sessions" (str done " of " total) nil)
     (stat-tile "Finish" (if finish (ch/fmt-date finish) "—")
                (cond (nil? slip)  "If every lift is Done"
                      (pos? slip)  (str slip " day" (when (> slip 1) "s") " later than planned")
                      :else        "On schedule"))]))

(defn- cal-cell [by-date today selected date]
  (let [s      (by-date date)
        status (some-> s ch/session-status)
        day    (subs (or date "") 8)
        flags  (cond-> []
                 (= date today)    (conj :cal-today)
                 (= date selected) (conj :cal-selected))]
    (cond
      (nil? date) [:div]
      (nil? s)    [:div (sx (into [:cal-cell :cal-empty] flags)) (str (parse-long day))]
      :else
      [:button (sx (into [:cal-cell] flags)
                   {:class (get-in cal-status [status :class])
                    :aria-label (str (ch/fmt-date date) ", Day " (:day s) ", "
                                     (get-in cal-status [status :label]))
                    :aria-pressed (str (= date selected))
                    :on {:click [[:cal/select date]]}})
       [:span (str (parse-long day))]
       [:span (sx :cal-mark) (get-in cal-status [status :mark])]])))

(defn- calendar
  "The plan's months, one at a time: ‹ › step through them. Opens on the
  month picked last, else the selected day's, else the first."
  [sched today selected picked]
  (let [by-date (into {} (map (juxt :date identity)) sched)
        yms     (ch/months (:date (first sched)) (:date (peek sched)))
        ym      (or (some #{picked} yms) (some #{(some-> selected (subs 0 7))} yms) (first yms))
        i       (.indexOf (to-array yms) ym)
        step    (fn [d label aria]
                  (let [to (get yms (+ i d))]
                    (ui/button {:variant :outline :size :icon :aria-label aria :disabled (nil? to)
                                :on {:click [[:cal/month to]]}} label)))]
    (ui/card {}
      (ui/card-content (sx :stack)
        [:div (sx :stack-tight)
         [:div (sx :between)
          (step -1 "‹" "Previous month")
          [:div (sx [:strong-sm :text-center] {:aria-live "polite"})
           (ch/month-title ym)
           [:div (sx :muted-xs) (inc i) " of " (count yms)]]
          (step 1 "›" "Next month")]
         [:div (sx :cal-grid)
          (for [d e/weekday-order]
            [:div (sx :cal-head {:replicant/key (name d)}) (subs (ch/weekday-short d) 0 2)])
          (for [[i date] (map-indexed vector (apply concat (ch/month-weeks ym)))]
            [:div {:replicant/key (str ym "-" i)} (cal-cell by-date today selected date)])]]
        [:div (sx :legend)
         (for [k cal-legend-order :let [{:keys [mark label class]} (cal-status k)]]
           [:span (sx :inline {:replicant/key (name k)})
            [:span (sx :legend-key {:class class}) mark] label])
         [:span (sx :inline) [:span (sx [:legend-key :cal-today])] "Today"]]))))

(defn- selected-session
  "The session of the day outlined on the calendar: the one tapped, else
  the next to do. Its title says which, so it reads as the calendar's."
  [cyc today s picked?]
  (when s
    (ui/card {}
      (ui/card-header {}
        (ui/card-title {} (ch/fmt-date (:date s))
                       (cond (= today (:date s)) " · today"
                             picked?             " · picked on the calendar"
                             :else               " · next session"))
        (ui/card-description {} "Week " (:week s) (when (:projected? s) " · planned")
                             " · tap another day to see its lifts"))
      (ui/card-content (sx :stack-sm)
        (session-row cyc today s)))))

(defn- log-row
  "One logged lift of an earlier plan, as done; the plan's word when it differed."
  [cyc i {:log/keys [date session track rx outcome sets note effort actual]}]
  (let [t (e/track cyc track) did (did-rx rx actual)]
    [:div (sx :log-row {:replicant/key (str "l" date "-" i)})
     [:div (sx [:stack-xs :grow])
      [:div (sx :strong-sm) (lift-icon (:rx/exercise did)) (:exercise/name (m/exercises (:rx/exercise did))) " · " (e/fmt-rx did)
       (when sets (str " · " (sets-label sets)))]
      [:div (sx :muted-xs) (ch/fmt-date date) " · session " (inc session)
       (when t (str " · " (name (:track/role t)))) " · earlier plan"]
      (plan-line rx actual)
      (note-line note effort)]
     (outcome-badge outcome)]))

(defn- week-card
  "The week picked on the chart, lift by lift: this plan's sessions in it as
  done or still planned, and lifts an earlier plan logged that week. This is
  where the history is read: one week at a time, from the chart."
  [state]
  (let [today  (today-date state)
        start  (or (:work/week state) (e/day->date (e/week-start (e/date->day today))))
        d0     (e/date->day start)
        in?    #(<= d0 (e/date->day %) (+ d0 6))
        cyc    (cycle* state)
        sesh   (filter #(in? (:date %)) (schedule* state))
        older  (for [{:keys [cycle log]} (:athlete/history (:athlete state))
                     [i en] (map-indexed vector log) :when (in? (:log/date en))]
                 [cycle i en])
        log    (log* state)]
    (ui/card {}
      (ui/card-header {}
        (ui/card-title {} "Lifts")
        (ui/card-description {} "Week of " (ch/fmt-date start) " · tap the chart for another week"))
      (ui/card-content (sx :stack-sm)
        (if (and (empty? sesh) (empty? older))
          [:p (sx :muted) "No lifts this week."]
          (list (for [[c i en] older] (log-row c i en))
                (for [s sesh] (session-row cyc today s))))
        (when (seq log)
          [:div {:replicant/key "remove"}
           (ui/button {:variant :outline :size :sm :on {:click [[:remove-last]]}} "Remove last entry")])))))

(defn- results-tiles
  "This plan so far, in three numbers: work done against what the logged
  sessions asked, mean effort, and lifts done another way than planned."
  [state]
  (let [log  (log* state)
        rows (e/plan-vs-done m/exercises (cycle* state) log)
        asked (reduce + (map :planned-kg rows))
        done  (reduce + (map :done-kg rows))
        changed (reduce + (map :changed rows))
        rated (count (keep :log/effort log))]
    (when (seq log)
      [:div (sx :tiles)
       (stat-tile "Done vs plan" (if (pos? asked) (str (js/Math.round (* 100 (/ done asked))) "%") "—")
                  (str (fmt-kg done) " of " (fmt-kg asked)))
       (stat-tile "Effort" (or (some-> (e/effort-avg log) str) "—")
                  (if (pos? rated) (str "mean of " rated " rated") "Rate lifts on Today"))
       (stat-tile "Changed" (str changed) (if (= 1 changed) "lift off-plan" "lifts off-plan"))])))

(defn progress-view [state]
  (let [cyc      (cycle* state)
        log      (log* state)
        today    (today-date state)
        sched    (schedule* state)
        ;; the session Today shows: a Partial one is finished, not next
        next-s   (first (filter #(#{:planned :open} (ch/session-status %)) sched))
        selected (or (:cal/selected state) (:date next-s))]
    [:div (sx :stack)
     [:h2 (sx :h2) "Progress"]
     (section-bar state :log)
     (case (section state :log)
       :calendar (if (empty? sched)
                   [:p (sx :muted) "This cycle is finished. See Today to move up a bell."]
                   (list
                    (stat-tiles sched log cyc)
                    (calendar sched today selected (:cal/month state))
                    (selected-session cyc today (some #(when (= selected (:date %)) %) sched)
                                      (some? (:cal/selected state)))))
       :results  (or (when-let [card (work-card state)]
                       (list card (results-tiles state) (week-card state)))
                     [:p (sx :muted) "Nothing to show yet. Plan your lifts, then log one."]))]))

;; --- Settings ----------------------------------------------------------------

(defn- bells-card [state]
  (let [{:athlete/keys [bells-kg]} (:athlete state)
        rev (:rev state)]
    (ui/card {}
      (ui/card-header {}
        (ui/card-title {} "Bells")
        (ui/card-description {} "The plan editor offers these. Which bell each lift uses is set on the Plan tab."))
      (ui/card-content (sx :content-gap)
        (ui/label {} "Bells you own (kg, comma separated)"
          (ui/input {:type "text" :inputmode "decimal" :replicant/key (str "bells-" rev)
                     :value (str/join ", " bells-kg)
                     :aria-invalid (some? (get-in state [:errors :bells]))
                     :on {:change [[:set-bells :event/target.value]]}}))
        (field-error state :bells)
        (ui/button {:variant :outline :on {:click [[:tab :plan] [:plan/edit]]}} "Change plan")))))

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
                        {:type "button" :replicant/key (name k) :aria-pressed (= k cur)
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
   (folded "Backup and restore"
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
      (ui/label {} "or paste a backup, then tap outside the box"
        (ui/textarea {:rows 3 :aria-invalid (some? (get-in state [:errors :import]))
                      :on {:change [[:import :event/target.value]]}}))
      (field-error state :import)])
   (when-let [raw (:unreadable state)]
     (folded "Unreadable data"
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

(defn toast-view [{:keys [toast undo]}]
  [:div (sx :toast)
   (when toast
     [:div (sx :toast-card)
      [:span (sx :toast-text) (:text toast)]
      (when (and (:undo? toast) (seq undo))
        (ui/button {:variant :outline :size :sm :on {:click [[:undo]]}} "Undo"))
      (ui/button {:variant :ghost :size :sm :aria-label "Dismiss" :on {:click [[:toast/dismiss]]}} "✕")])])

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
   (ui/button {:size :lg :on {:click [[:tab :today]]}} "Go to Today")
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

(defn app [state]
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
     :plan     (plan-view state)
     :log      (progress-view state)
     :settings (settings-view state)
     :guide    (guide-view state))
   (toast-view state)
   ;; bottom: the tabs, where a thumb reaches one-handed
   [:div (sx :tab-bar)
    [:div (sx :tab-bar-inner)
     (ui/tabs-list {}
       (for [[k label] tabs]
         (ui/tab-trigger {:replicant/key (name k) :active? (= k (:tab state))
                          :on {:click [[:tab k]]}}
                         label)))]]])
