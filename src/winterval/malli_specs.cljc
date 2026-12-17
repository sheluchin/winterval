(ns winterval.malli-specs
  "The one registry of Malli schemas for winterval. Everything (guardrails
  >defn gspecs, the app's storage validation, tests) refers to these by
  keyword, e.g. ::ms/rx.

  Registered into guardrails' registry unconditionally (not via >def, which is
  compiled away when guardrails is off) because the app validates stored data
  with them at runtime."
  (:require [com.fulcrologic.guardrails.malli.registry :as gr.reg]
            [malli.core :as m]
            [malli.error :as me]))

(def schemas
  {;; --- Exercise catalog -------------------------------------------------
   ::kind      [:enum :ballistic :grind]
   ;; :bilateral = both hands / symmetric (swing, squat) -> reps count once
   ;; :alternating = every rung is done L then R, weak side first
   ::sided     [:enum :bilateral :alternating]
   ::exercise  [:map
                [:exercise/id :keyword]
                [:exercise/name :string]
                [:exercise/kind ::kind]
                [:exercise/sided ::sided]
                [:exercise/rate-per-min {:optional true} pos?]
                ;; default programming when the lift is put in a plan
                [:exercise/program {:optional true} ::program]
                ;; main exercise this is a variation of, and the variation's short label
                [:exercise/family {:optional true} :keyword]
                [:exercise/variation {:optional true} :string]
                ;; complexity ladder, used when no heavier bell exists
                [:exercise/harder {:optional true} [:vector :keyword]]]
   ::family    [:map
                [:family/id :keyword]
                [:family/name :string]
                [:family/kind ::kind]
                [:family/variations [:vector {:min 1}
                                     [:map [:exercise/id :keyword] [:exercise/name :string]
                                      [:exercise/variation :string] [:exercise/sided ::sided]
                                      [:exercise/program ::program]]]]]
   ::families  [:vector ::family]
   ::exercises [:map-of :keyword ::exercise]

   ;; --- Prescription (Wildman's log format) -------------------------------
   ;; rungs = reps per side within one set: EMOM 5/5 -> [5]; ladder -> [3 2 1]
   ::kg        [:and number? pos?]
   ::rungs     [:vector {:min 1} pos-int?]
   ::timing    [:multi {:dispatch :timing/type}
                [:emom       [:map [:timing/type [:= :emom]]]]
                [:fixed-rest [:map [:timing/type [:= :fixed-rest]]
                              [:timing/rest-s pos-int?]]]
                [:continuous [:map [:timing/type [:= :continuous]]]]]
   ::shape     [:map [:sets pos-int?] [:rungs ::rungs]]
   ::shapes    [:vector ::shape]
   ::rx        [:map
                [:rx/exercise :keyword]
                [:rx/kg ::kg]
                [:rx/sets pos-int?]
                [:rx/rungs ::rungs]
                [:rx/timing ::timing]]

   ;; --- Schemes: generate the ordered space of shapes ---------------------
   ::scheme    [:multi {:dispatch :scheme/type}
                ;; add sets at fixed rungs: 1..max-sets x rungs
                [:volume  [:map [:scheme/type [:= :volume]]
                           [:scheme/rungs ::rungs]
                           [:scheme/max-sets pos-int?]]]
                ;; reverse ladders: top..1, add ladders to max, then add a rung
                ;; on top and drop ladders so volume is kept
                [:ladder  [:map [:scheme/type [:= :ladder]]
                           [:scheme/start-top pos-int?]
                           [:scheme/max-top pos-int?]
                           [:scheme/max-ladders pos-int?]]]
                ;; same volume, +1 rep per set, sets = floor(volume / reps)
                [:density [:map [:scheme/type [:= :density]]
                           [:scheme/volume pos-int?]
                           [:scheme/from-reps pos-int?]
                           [:scheme/to-reps pos-int?]]]]

   ;; --- Tracks ------------------------------------------------------------
   ;; Light tracks walk the scheme; heavy tracks are derived: biggest shape
   ;; whose work is strictly below the paired light session.
   ::role      [:enum :light :heavy]
   ::advance   [:multi {:dispatch :advance/type}
                [:walk  [:map [:advance/type [:= :walk]]
                         [:advance/start ::shape]
                         [:advance/every pos-int?]]]
                [:below [:map [:advance/type [:= :below]]
                         [:advance/track :keyword]]]]
   ::track     [:map
                [:track/id :keyword]
                [:track/exercise :keyword]
                [:track/role ::role]
                [:track/kg ::kg]
                [:track/scheme ::scheme]
                [:track/timing ::timing]
                [:track/advance ::advance]]

   ;; --- Cycle: week template + tracks -------------------------------------
   ::weekday   [:enum :mon :tue :wed :thu :fri :sat :sun]
   ::day       [:map
                [:day/label :string]
                [:day/weekday ::weekday]
                ;; which training day of the setup, and which of its two turns
                ;; (0: lift 1 heavy; 1: swapped); absent in hand-written cycles
                [:day/group {:optional true} nat-int?]
                [:day/turn {:optional true} [:enum 0 1]]
                [:day/slots [:vector :keyword]]]   ; track ids, in order
   ::on-done   [:enum :heavier :complexity :density]
   ::cycle     [:map
                [:cycle/id :keyword]
                [:cycle/week [:vector {:min 1} ::day]]
                [:cycle/tracks [:map-of :keyword ::track]]
                [:cycle/on-complete [:vector ::on-done]]]

   ;; --- Athlete state -----------------------------------------------------
   ::outcome   [:enum :done :partial]
   ::log-entry [:map
                [:log/date :string]
                [:log/session nat-int?]   ; day = session mod (count week)
                [:log/track :keyword]
                [:log/rx ::rx]
                [:log/outcome ::outcome]
                ;; sets actually done, when they differ from :rx/sets; logged
                ;; volume only, it doesn't change progression
                [:log/sets {:optional true} nat-int?]
                [:log/note {:optional true} [:string {:min 1 :max 500}]]
                [:log/effort {:optional true} ::effort]
                ;; what was done where it differs from :log/rx (another
                ;; variation or bell); progression still follows :log/rx
                [:log/actual {:optional true} ::actual]]
   ::actual    [:map
                [:rx/exercise {:optional true} :keyword]
                [:rx/kg {:optional true} ::kg]]
   ;; how hard a logged lift felt: 1 easy .. 10 all-out
   ::effort    [:int {:min 1 :max 10}]
   ::log       [:vector ::log-entry]
   ;; :theme absent is :dark, the look before there was a choice
   ::prefs     [:map [:sound? :boolean] [:vibrate? :boolean]
                [:theme {:optional true} [:enum :dark :light :auto]]]
   ::athlete   [:map
                [:athlete/bells-kg [:vector ::kg]]
                [:athlete/cycle ::cycle]
                [:athlete/log ::log]
                [:athlete/prefs {:optional true} ::prefs]
                ;; earlier plans, oldest first
                [:athlete/history {:optional true} [:vector ::past-plan]]]
   ::past-plan [:map
                [:cycle ::cycle]
                [:log ::log]
                ;; absent on plans archived before these were recorded
                [:ended {:optional true} ::date]
                [:reason {:optional true} [:enum :changed :completed]]]

   ;; --- Engine results ----------------------------------------------------
   ::slot      [:map
                [:track ::track]
                [:entry [:maybe ::log-entry]]
                [:rx ::rx]]
   ::today     [:map
                [:session nat-int?]
                [:week pos-int?]
                [:day ::day]
                [:slots [:vector ::slot]]]
   ::plan-week [:map
                [:week pos-int?]
                [:days [:vector [:map [:day :string] [:rx [:vector ::rx]]]]]]
   ::plan      [:vector ::plan-week]
   ::step-kind [:enum :advance :hold :repeat :follows-light]
   ::next-step [:map [:rx ::rx] [:kind ::step-kind]]

   ;; --- Plan setup ---------------------------------------------------------
   ::program    [:map
                 [:program/scheme ::scheme]
                 [:program/timing ::timing]
                 [:program/start ::shape]
                 [:program/every pos-int?]]
   ::lift       [:map
                 [:lift/exercise :keyword]
                 [:lift/light-kg ::kg]
                 [:lift/heavy-kg ::kg]]
   ;; One training day, done on two weekdays: the first trains lift 1 heavy,
   ;; lift 2 light, lift 3 heavy; the second swaps them
   ::train-day  [:map
                 [:setup/lifts [:vector {:min 1 :max 3} ::lift]]
                 [:setup/days [:tuple ::weekday ::weekday]]]
   ::setup      [:map
                 [:setup/groups [:vector {:min 1 :max 3} ::train-day]]]
   ;; a setup while the plan editor changes it: a training day may have any
   ;; number of lifts and weekdays until it is saved
   ::draft      [:map
                 [:setup/groups [:vector [:map
                                          [:setup/lifts [:vector ::lift]]
                                          [:setup/days [:vector ::weekday]]]]]]
   ;; one weekday of a setup's week
   ::week-day   [:map
                 [:weekday ::weekday]
                 [:sessions [:vector [:map
                                      [:group nat-int?]
                                      [:label :string]
                                      [:lifts [:vector [:map
                                                        [:exercise :keyword]
                                                        [:role ::role]
                                                        [:kg ::kg]]]]]]]]
   ::plan-change [:map
                  [:athlete ::athlete]
                  [:kind ::save-kind]]
   ;; what saving a plan does: nothing; other weekdays only; other
   ;; variations or bells of the same lifts (and maybe weekdays), progress
   ;; kept; or a new plan
   ::save-kind  [:enum :same :days :lifts :new]
   ::plan-row   [:map
                 [:setup ::setup]
                 [:started [:maybe ::date]]   ; first logged lift
                 [:ended [:maybe ::date]]     ; nil for the current plan
                 [:current? :boolean]
                 [:reason [:maybe [:enum :changed :completed]]]
                 [:sessions nat-int?]]        ; sessions fully logged

   ;; --- Calendar & progress -----------------------------------------------
   ::date       [:re #"^\d{4}-\d{2}-\d{2}$"]   ; local YYYY-MM-DD
   ;; the day of the last backup made on this phone: its own storage key,
   ;; outside ::athlete, so restoring or undoing never changes it
   ::backed-up  ::date
   ;; Today's backup reminder: none made yet, or days since the last one
   ::backup-due [:maybe [:or [:= :never] nat-int?]]
   ::sched-slot [:map [:track :keyword] [:rx ::rx] [:outcome [:maybe ::outcome]]
                 [:sets {:optional true} nat-int?]
                 [:note {:optional true} :string]
                 [:effort {:optional true} ::effort]
                 [:actual {:optional true} ::actual]]
   ::session    [:map
                 [:session nat-int?]
                 [:week pos-int?]
                 [:day :string]
                 [:weekday ::weekday]
                 [:date ::date]
                 [:projected? :boolean]       ; nothing logged yet
                 ;; its day passed unlogged, so it moved to today
                 [:late-from {:optional true} ::date]
                 [:slots [:vector ::sched-slot]]]
   ::schedule   [:vector ::session]
   ::week-reps  [:map [:week pos-int?] [:done nat-int?] [:planned nat-int?]]
   ;; a calendar week (Monday) of work, kg moved, across every plan
   ;; :asked, what the plan asked for (logged as prescribed + planned): the chart's plan line
   ::work-week  [:map [:start ::date] [:done nat-int?] [:planned nat-int?]
                 [:asked {:optional true} nat-int?]
                 [:forecast {:optional true} nat-int?]
                 ;; mean effort (1-10) of the week's rated lifts, when any are
                 [:effort {:optional true} number?]]
   ;; a week of the current plan as Train counts them (Week 1, 2, ...): kg
   ;; its sessions ask for, and kg its logged lifts did
   ::week-work  [:map [:week pos-int?] [:asked nat-int?] [:done nat-int?]]
   ;; one lift of the current plan: its logged sessions, planned against done
   ::lift-diff  [:map
                 [:track :keyword]
                 [:sessions nat-int?]
                 [:changed nat-int?]                ; sessions with another variation or bell
                 [:planned-kg nat-int?]             ; work the logged sessions prescribed
                 [:done-kg nat-int?]                ; work actually done in them
                 [:last [:maybe ::rx]]              ; the last session as done
                 [:last-plan [:maybe ::rx]]]        ; and as planned
   ::plan-switch [:map [:date ::date] [:lifts [:vector :string]]]
   ::progress   [:map
                 [:done nat-int?]
                 [:total nat-int?]
                 [:week pos-int?]
                 [:weeks nat-int?]
                 [:finish [:maybe ::date]]]

   ;; --- Timer -------------------------------------------------------------
   ;; :start is when the current stretch began (ms); for the first set it is
   ;; in the future, after the lead-in countdown
   ::timer       [:map
                  [:track :keyword]
                  [:rx ::rx]
                  [:start int?]
                  [:done nat-int?]
                  [:mode [:enum :emom :fixed-rest]]]
   ::timer-phase [:map
                  [:phase [:enum :lead-in :work :rest :finished]]
                  [:set nat-int?]                      ; 0-based set in play
                  [:left [:maybe pos-int?]]]           ; whole seconds to the next change
   ::cue         [:maybe [:enum :lead-tick :end-tick :go :finish]]

   ;; --- Workout card corners ------------------------------------------------
   ;; one corner of a card: label, big value, optional unit and small print;
   ;; :live while it shows the running timer
   ::cell        [:map [:label :string] [:value :string]
                  [:unit {:optional true} :string]
                  [:extra {:optional true} :string]
                  [:live {:optional true} :boolean]]
   ::cells       [:tuple ::cell ::cell ::cell ::cell]

   ;; --- Stats chart window ----------------------------------------------------
   ;; how much time the chart shows (winterval.vocab/chart-ranges)
   ::chart-range  [:enum :3m :6m :1y :2y :all]
   ;; what the chart shows: its rows (weeks, or months summed when :monthly?),
   ;; and the :work/offset (weeks) ‹ and › move to; nil when that way is the edge
   ::chart-window [:map
                   [:rows [:vector ::work-week]]
                   [:monthly? :boolean]
                   [:prev [:maybe int?]]
                   [:next [:maybe int?]]]

   ;; --- UI ----------------------------------------------------------------
   ::classes   [:vector :string]
   ::attrs     [:map [:class {:optional true} ::classes]]
   ::recipe    [:map [:base ::attrs]]

   ;; --- Navigation: one browser history entry --------------------------------
   ;; the screen, and whether Change plan is open
   ::place        [:map [:tab :keyword] [:plan? :boolean]]
   ;; the history call that records a move made in the app
   ::history-step [:or [:tuple [:= :back]] [:tuple [:enum :push :replace] ::place]]
   ::actions      [:vector [:cat :keyword [:* :any]]]})

(gr.reg/merge-schemas! schemas)

(defn validate
  "Validate `value` against registered schema `k`."
  [k value]
  (m/validate k value {:registry gr.reg/registry}))

(defn explain
  "Humanized explanation of why `value` fails `k`, or nil when it's valid."
  [k value]
  (some-> (m/explain k value {:registry gr.reg/registry}) me/humanize))
