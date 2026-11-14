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
  {:shell       {:class ["mx-auto" "grid" "max-w-xl" "grid-cols-[minmax(0,1fr)]" "gap-5" "px-4" "pb-44"]}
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
   :rx          {:class ["text-4xl" "font-bold" "tabular-nums"]}
   :num         {:class ["font-medium" "tabular-nums"]}
   :timer-box   {:class ["grid" "gap-4" "rounded-lg" "bg-muted" "p-5" "text-center"]}
   :timer-big   {:class ["text-9xl" "font-extrabold" "leading-none" "tabular-nums"]}
   :timer-sub   {:class ["mt-3" "text-lg" "text-muted-foreground"]}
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
   :readout     {:class ["font-semibold" "text-foreground" "tabular-nums"]}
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

(def weekdays [[:mon "Monday"] [:tue "Tuesday"] [:wed "Wednesday"] [:thu "Thursday"]
               [:fri "Friday"] [:sat "Saturday"] [:sun "Sunday"]])

(defn weekday-name [k] (some (fn [[d n]] (when (= d k) n)) weekdays))

(def prefs [[:sound? "Beep"] [:vibrate? "Vibrate"]])

(defn pref-label [k] (some (fn [[p n]] (when (= p k) n)) prefs))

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

(defn- ladder-minutes [top] (case top 1 0.5 2 0.75 3 1.25 4 1.75 5 2.5 (* top 0.5)))

(defn est-minutes [{:rx/keys [exercise sets rungs timing]}]
  (case (:timing/type timing)
    :emom sets
    :fixed-rest (let [{:exercise/keys [rate-per-min sided]} (m/exercises exercise)
                      work (cond (> (count rungs) 1) (ladder-minutes (first rungs))
                                 rate-per-min (/ (e/total-reps sided {:sets 1 :rungs rungs}) rate-per-min)
                                 :else 0.5)
                      rest (/ (:timing/rest-s timing) 60)]
                  (js/Math.round (- (* sets (+ work rest)) rest)))
    nil))

(defn- field-error [state k]
  (when-let [msg (get-in state [:errors k])] [:p (sx :error) msg]))

;; --- Timer -------------------------------------------------------------------

(defn- big [x] [:div (sx :timer-big) x])
(defn- sub [& xs] (into [:div (sx :timer-sub)] xs))

(defn- alternating? [rx]
  (= :alternating (get-in m/exercises [(:rx/exercise rx) :exercise/sided])))

(defn timer-view [{:keys [timer now]}]
  (let [{:keys [rx mode done]} timer
        {:keys [phase left] n :set} (t/phase (dissoc timer :phase) now)
        sets  (:rx/sets rx)
        rungs (:rx/rungs rx)
        unit  (if (and (= mode :fixed-rest) (> (count rungs) 1)) "ladder" "set")
        stop  (ui/button (sx :full {:variant :ghost :on {:click [[:timer/stop]]}}) "Stop timer")]
    [:div (sx :timer-box)
     (case phase
       :lead-in  [:div (big left) (sub "Get ready: " unit " 1 of " sets " starts on the beep")]
       :finished [:div (big "Done") (sub "Log how it went below")]
       :rest     [:div (big left) (sub "Rest. Then " unit " " (inc n) " of " sets)]
       :work     (if (= mode :emom)
                   [:div (big left)
                    (sub "Set " (inc n) " of " sets ": do " (str/join "/" rungs)
                         " now, then rest until the beep")]
                   [:div (big "Go")
                    (sub unit " " (inc n) " of " sets ": "
                         (if (> (count rungs) 1)
                           (str (str/join "-" rungs)
                                (when (alternating? rx) ", left then right each rung"))
                           (str (first rungs) " reps" (when (alternating? rx) " per side"))))]))
     (when (and (= mode :fixed-rest) (< done sets) (not= phase :lead-in))
       (ui/button (sx :full {:size :lg :on {:click [[:timer/set-done]]}})
                  (str "Finished " unit " " (inc done) ", start rest")))
     stop]))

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

(defn- note-line
  "A saved note, shown under its lift in lists."
  [note]
  (when note [:div (sx :note) "“" note "”"]))

(defn slot-card [state session {:keys [track rx entry]}]
  (let [id      (:track/id track)
        timing? (= id (get-in state [:timer :track]))]
    (ui/card {:replicant/key (str id)}
      (ui/card-header {}
        [:div (sx :between)
         (ui/card-title {} (ex-name track))
         (role-badge (:track/role track))]
        (ui/card-description {} "About " (est-minutes rx) " min"))
      (ui/card-content (sx :content-gap)
        [:div (sx :rx) (e/fmt-rx rx)]
        [:p (sx :body) (e/describe (:exercise/sided (ex track)) rx)]
        (cond
          entry   [:div (sx :stack-sm)
                   [:div (sx :between)
                    [:div (sx :inline)
                     [:span (sx :muted) "Logged"] (outcome-badge (:log/outcome entry))]
                    (unlog-button id session)]
                   (sets-stepper id session entry)
                   (note-field id session entry (ex-name track))]
          timing? (timer-view state)
          :else   (ui/button (sx :full {:size :lg :on {:click [[:timer/start id]]}})
                             "Start timer")))
      ;; one way to log: Done, then lower Sets done if you stopped short
      (when-not entry
        (let [{:keys [label mark]} (outcomes :done)]
          (ui/card-footer {}
            (ui/button (sx :grow {:size :touch :on {:click [[:log id :done]]}})
                       (str mark " " label))))))))

(defn summary-card
  "Rule 4: a clear end to the session before moving on."
  [state session]
  (let [cyc     (cycle* state)
        log     (log* state)
        days    (:cycle/week cyc)
        day     (nth days (mod session (count days)))
        week    (inc (quot session (count days)))
        entries (filter #(= session (:log/session %)) log)
        next    (:day (e/today cyc m/exercises log))]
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
            [:span (sx :strong-sm) (ex-name t) " · " (e/fmt-rx rx)]
            [:div (sx :inline) (outcome-badge outcome) (unlog-button track session)]]
           (sets-stepper track session entry)
           (note-field track session entry (ex-name t))
           [:div (sx :muted-xs)
            (case (:kind step)
              :advance       (str "Next time: " (e/fmt-rx (:rx step)))
              :hold          (str "Next time: " (e/fmt-rx (:rx step)) " again (top of this cycle)")
              :repeat        (str "Next time repeats " (e/fmt-rx (:rx step)))
              :follows-light "Next heavy session is set after your light day")]])
        [:p (sx :muted) "Next session: Day " (:day/label next) ", "
         (weekday-name (:day/weekday next)) "."])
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

(declare schedule*)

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
         [:div
          [:h2 (sx :h2) "Week " week " · Day " (:day/label day)]
          (if-let [late (:late-from (first (filter #(= session (:session %)) (schedule* state))))]
            [:p (sx :muted) "Missed " (ch/fmt-date late) ". Do it today; later sessions move with it."]
            [:p (sx :muted) (weekday-name (:day/weekday day))])]
         (for [s slots] (slot-card state session s))]))))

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
   (for [{:keys [track rx outcome sets note]} (:slots s)
         :let [t (e/track cyc track)]]
     [:div {:replicant/key (str track)}
      [:div (sx :plan-line)
       [:span (sx :plan-label) (ex-name t) (role-badge (:track/role t))]
       [:span (sx :inline)
        [:span (sx :num) (e/fmt-rx rx)]
        (when sets [:span (sx :muted-xs) (sets-label sets)])
        (when outcome (outcome-badge outcome))]]
      (note-line note)])])

(defn- timeline-week [cyc cur today [week sessions]]
  (let [now? (= week cur)]
    (ui/card {:replicant/key (str "w" week) :emphasis (if now? :ring :none)}
      (ui/card-header {}
        [:div (sx :between)
         (ui/card-title {} "Week " week)
         (when now? (ui/badge {} "This week"))])
      (ui/card-content (sx :stack-sm)
        (for [s sessions] (session-row cyc today s))))))

;; --- Plan setup, editor and history -------------------------------------------

(declare folded)

(defn- ex-name* [id] (get-in m/exercises [id :exercise/name] (name id)))

(defn- lift-line [{:lift/keys [exercise light-kg heavy-kg]}]
  [:div (sx :plan-line {:replicant/key (name exercise)})
   [:span (sx :strong-sm) (ex-name* exercise)]
   [:span (sx :num) light-kg " / " heavy-kg " kg"]])

(defn- days-text [[a b]]
  (str "Day A " (weekday-name a) " · Day B " (weekday-name b)))

(defn- current-plan-card [{:keys [setup started]}]
  (ui/card {}
    (ui/card-header {}
      [:div (sx :between)
       (ui/card-title {} "Your plan")
       (ui/button {:variant :outline :size :sm :on {:click [[:plan/edit]]}} "Change plan")]
      (ui/card-description {}
        (if started (str "Started " (ch/fmt-date started)) "Starts with your first logged lift")
        " · " (days-text (:setup/days setup))))
    (ui/card-content (sx :stack-tight)
      [:div (sx :muted-xs) "Light / heavy bell"]
      (map lift-line (:setup/lifts setup)))))

(defn- kg-select [i k value bells]
  (ui/select {:on {:change [[:plan/set-lift i k :event/target.value]]}}
    (for [kg bells]
      [:option {:value (str kg) :selected (= kg value)} (str kg " kg")])))

(defn- family-select
  "The main exercise, grouped by how it's trained."
  [i value]
  (let [fam (get-in m/exercises [value :exercise/family])]
    (ui/select {:on {:change [[:plan/set-family i :event/target.value]]}}
      (for [[kind label] [[:ballistic "Ballistic: every minute on the minute"]
                          [:grind "Grind: ladders or sets with rest"]]]
        [:optgroup {:label label :replicant/key (name kind)}
         (for [f m/families
               :when (= kind (:family/kind f))]
           [:option {:value (name (:family/id f)) :selected (= (:family/id f) fam)}
            (:family/name f)])]))))

(defn- variation-select
  "Variations of the chosen main exercise; ones already in the plan are off."
  [i value used]
  (let [fam (m/family-index (get-in m/exercises [value :exercise/family]))]
    (ui/select {:on {:change [[:plan/set-lift i :lift/exercise :event/target.value]]}}
      (for [{:exercise/keys [id variation]} (:family/variations fam)]
        [:option {:value (name id) :selected (= id value)
                  :disabled (and (used id) (not= id value))}
         variation]))))

(defn- plan-editor [state]
  (let [{:setup/keys [lifts days]} (:plan/draft state)
        bells (sort (distinct (concat (get-in state [:athlete :athlete/bells-kg])
                                      (mapcat (juxt :lift/light-kg :lift/heavy-kg) lifts))))
        used  (set (map :lift/exercise lifts))]
    (ui/card {:emphasis :ring}
      (ui/card-header {}
        (ui/card-title {} "Change plan")
        (ui/card-description {}
          "Pick 1 to 3 lifts. Day A trains lift 1 heavy and lift 2 light; Day B swaps them. "
          "New lifts or bells start a new plan today and keep the old one in Plan history. "
          "Changing only the days keeps your progress."))
      (ui/card-content (sx :stack)
        (for [[i {:lift/keys [exercise light-kg heavy-kg]}] (map-indexed vector lifts)]
          [:div (sx :stack-sm {:replicant/key (str "lift" i)})
           [:div (sx :between)
            [:div (sx :strong-sm) "Lift " (inc i)]
            (when (> (count lifts) 1)
              (ui/button {:variant :ghost :size :sm :on {:click [[:plan/remove-lift i]]}} "Remove"))]
           [:div (sx :two-col)
            (ui/label {} "Exercise" (family-select i exercise))
            (ui/label {} "Variation" (variation-select i exercise used))]
           [:div (sx :two-col)
            (ui/label {} "Light bell" (kg-select i :lift/light-kg light-kg bells))
            (ui/label {} "Heavy bell" (kg-select i :lift/heavy-kg heavy-kg bells))]])
        (when (< (count lifts) 3)
          (ui/button {:variant :outline :on {:click [[:plan/add-lift]]}} "Add a lift"))
        [:div (sx :two-col)
         (for [[i label] [[0 "Day A"] [1 "Day B"]]]
           (ui/label {:replicant/key label} label
             (ui/select {:on {:change [[:plan/set-day i :event/target.value]]}}
               (for [[d n] weekdays]
                 [:option {:value (name d) :selected (= d (nth days i))} n]))))]
        (for [msg (get-in state [:errors :plan])]
          [:p (sx :error {:replicant/key msg}) msg]))
      (ui/card-footer (sx :stack-sm)
        (ui/button (sx :full {:size :lg :on {:click [[:plan/save]]}}) "Save plan")
        (ui/button (sx :full {:variant :ghost :on {:click [[:plan/cancel]]}}) "Cancel")))))

(defn- date-y [d] (str (ch/fmt-date d) " " (subs d 0 4)))

(defn- past-log [cyc log]
  (folded (str "Logged lifts (" (count log) ")")
    [:div (sx :stack-tight)
     (for [[i {:log/keys [date track rx outcome sets note]}] (map-indexed vector log)
           :let [t (e/track cyc track)]]
       [:div {:replicant/key (str i)}
        [:div (sx :plan-line)
         [:span (sx :muted-xs) date " · " (ex-name t) " " (name (:track/role t))]
         [:span (sx :inline) [:span (sx :num) (e/fmt-rx rx)]
          (when sets [:span (sx :muted-xs) (sets-label sets)])
          (outcome-badge outcome)]]
        (note-line note)])]))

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
          (map lift-line (:setup/lifts setup))
          (when (and past (seq (:log past))) (past-log (:cycle past) (:log past)))]])]]))

(defn- fmt-kg [n]
  (str (.toLocaleString n "en-GB") " kg"))

(defn- work-card
  "Every plan on one time axis: weekly work done and still planned, where
  each new plan took over, and today. Tap a week for its numbers."
  [state]
  (let [today    (today-date state)
        athlete  (:athlete state)
        weeks    (e/work-weeks m/exercises athlete today)
        changes  (e/plan-changes m/exercises athlete today)
        this-wk  (e/day->date (e/week-start (e/date->day today)))
        selected (or (:work/week state) this-wk)
        {:keys [done planned]} (some #(when (= selected (:start %)) %) weeks)
        change   (some #(when (= selected (e/day->date (e/week-start (e/date->day (:date %))))) %)
                       changes)]
    (when (seq weeks)
      (ui/card {}
        (ui/card-header {}
          (ui/card-title {} "Work over time")
          (ui/card-description {} "kg moved per week, every plan"))
        (ui/card-content (sx :stack-sm)
          ;; readout for the selected week: values lead, labels follow
          [:div (sx :stack-xs)
           [:div (sx :strong-sm) "Week of " (ch/fmt-date selected)]
           [:div (sx :muted)
            [:span (sx :readout) (fmt-kg (or done 0))] " done"
            (when (pos? (or planned 0)) [:span " · " [:span (sx :readout) (fmt-kg planned)] " planned"])]
           (when change
             [:div (sx :muted) "New plan: " (str/join " + " (:lifts change))])]
          (ch/work-chart weeks changes today selected)
          [:div (sx :legend)
           [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-done)]"]})] "Done"]
           [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-planned)]"]})] "Planned"]
           [:span (sx :inline) [:span (sx :legend-rule {:class ["border-dashed" "border-foreground"]})] "New plan"]
           [:span (sx :inline) [:span (sx :legend-rule {:class ["border-ring"]})] "Today"]])))))

(defn plan-view [state]
  (let [cyc        (cycle* state)
        today      (today-date state)
        sched      (schedule* state)
        cur        (:week (e/progress sched))
        weeks      (sort-by key (group-by :week sched))
        [past now] (split-with #(< (key %) cur) weeks)]
    [:div (sx :stack)
     [:h2 (sx :h2) "Plan"]
     (if (:plan/draft state)
       (plan-editor state)
       (current-plan-card (first (e/plan-timeline m/exercises (:athlete state) today))))
     (work-card state)
     (plan-history state)
     [:div
      [:h3 (sx :h3) "Sessions"]
      [:p (sx :muted) "Dates follow your training days. Logged lifts show their result; "
       "the rest assume Done, and a Partial lift pushes them back."]]
     (when (seq past)
       (ui/button {:variant :outline :on {:click [[:plan/toggle-past]]}}
                  (if (:plan/show-past? state)
                    "Hide earlier weeks"
                    (str "Show " (count past) " earlier week" (when (> (count past) 1) "s")))))
     (when (:plan/show-past? state) (for [w past] (timeline-week cyc cur today w)))
     (if (seq now)
       (for [w now] (timeline-week cyc cur today w))
       [:p (sx :muted) "This cycle's plan is finished. See Today to move up a bell."])]))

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

(defn- calendar [sched today selected]
  (let [by-date (into {} (map (juxt :date identity)) sched)]
    (ui/card {}
      (ui/card-content (sx :stack)
        (for [ym (ch/months (:date (first sched)) (:date (peek sched)))]
          [:div (sx :stack-tight {:replicant/key ym})
           [:div (sx :strong-sm) (ch/month-title ym)]
           [:div (sx :cal-grid)
            (for [d e/weekday-order]
              [:div (sx :cal-head {:replicant/key (name d)}) (subs (ch/weekday-short d) 0 2)])
            (for [[i date] (map-indexed vector (apply concat (ch/month-weeks ym)))]
              [:div {:replicant/key (str ym "-" i)} (cal-cell by-date today selected date)])]])
        [:div (sx :legend)
         (for [k cal-legend-order :let [{:keys [mark label class]} (cal-status k)]]
           [:span (sx :inline {:replicant/key (name k)})
            [:span (sx :legend-key {:class class}) mark] label])
         [:span (sx :inline) [:span (sx [:legend-key :cal-today])] "Today"]]))))

(defn- selected-session [cyc today s]
  (when s
    (ui/card {}
      (ui/card-content (sx :stack-sm)
        [:div (sx :muted-xs) "Week " (:week s) (when (:projected? s) " · planned")]
        (session-row cyc today s)))))

(defn- chart-lifts
  "One chart per lift in the current plan, in plan order."
  [cyc]
  (for [{:lift/keys [exercise]} (:setup/lifts (e/cycle-setup cyc))]
    [exercise (ex-name* exercise)]))

(defn- reps-chart [sched week [ex-id title]]
  (let [rows (e/weekly-reps m/exercises sched ex-id)
        {:keys [done planned]} (some #(when (= week (:week %)) %) rows)]
    [:div (sx :stack-tight {:replicant/key (name ex-id)})
     [:div (sx :between)
      [:div (sx :strong-sm) title]
      ;; readout for the selected week: values lead, labels follow
      [:div (sx :muted-xs)
       "Week " week ": " [:span (sx :readout) (or done 0)] " done · "
       [:span (sx :readout) (or planned 0)] " planned"]]
     (ch/columns rows week (str title " reps per week: "
                                (str/join ", " (for [r rows]
                                                 (str "week " (:week r) " " (:done r) " done "
                                                      (:planned r) " planned")))))]))

(defn- reps-charts [cyc sched week]
  (ui/card {}
    (ui/card-header {}
      (ui/card-title {} "Reps per week")
      [:div (sx :legend)
       [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-done)]"]})] "Done"]
       [:span (sx :inline) [:span (sx :legend-swatch {:class ["bg-[var(--viz-planned)]"]})] "Planned"]
       [:span (sx :muted-xs) "Tap a week for its numbers"]])
    (ui/card-content (sx :stack)
      (for [l (chart-lifts cyc)] (reps-chart sched week l)))))

(defn- history [state]
  (let [log (log* state)
        cyc (cycle* state)]
    [:div (sx :stack-sm)
     [:div (sx :between)
      [:h3 (sx :h3) "History"]
      (when (seq log)
        (ui/button {:variant :outline :size :sm :on {:click [[:remove-last]]}} "Remove last entry"))]
     (if (empty? log)
       [:p (sx :muted) "Nothing logged yet. Lifts appear here after you tap Done."]
       (ui/card {:density :flush}
         (for [[i {:log/keys [date session track rx outcome sets note]}] (reverse (map-indexed vector log))
               :let [t (e/track cyc track)]]
           [:div (sx :log-row {:replicant/key (str "l" i)})
            [:div (sx [:stack-xs :grow])
             [:div (sx :strong-sm) (ex-name t) " · " (e/fmt-rx rx)
              (when sets (str " · " (sets-label sets)))]
             [:div (sx :muted-xs) date " · session " (inc session) " · " (name (:track/role t))]
             (note-line note)]
            (outcome-badge outcome)])))]))

(defn progress-view [state]
  (let [cyc      (cycle* state)
        log      (log* state)
        today    (today-date state)
        sched    (schedule* state)
        {:keys [week]} (e/progress sched)
        next-s   (first (filter #(not= :done (ch/session-status %)) sched))
        selected (or (:cal/selected state) (:date next-s))]
    [:div (sx :stack)
     [:h2 (sx :h2) "Progress"]
     (if (empty? sched)
       [:p (sx :muted) "This cycle is finished. See Today to move up a bell."]
       (list
        (stat-tiles sched log cyc)
        (calendar sched today selected)
        (selected-session cyc today (some #(when (= selected (:date %)) %) sched))
        (reps-charts cyc sched (or (:chart/week state) week))))
     (history state)]))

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

(defn- folded [title & body]
  (into [:details (sx :details)] (cons [:summary (sx :summary-el) title] body)))

(defn settings-view [state]
  [:div (sx :stack)
   [:h2 (sx :h2) "Settings"]
   (bells-card state)
   (schedule-card state)
   (timer-card state)
   (folded "Backup and restore"
     [:div (sx :content-gap)
      [:p (sx :muted) "Your data lives on this phone only. Copy this text somewhere safe."]
      (ui/textarea {:readonly true :rows 4 :value (pr-str (:athlete state))})
      (ui/label {} "Restore: paste a backup, then tap outside the box"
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
  [:main (sx :shell)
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
