(ns winterval.app
  (:require [cljs.reader :as reader]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [replicant.dom :as r]
            [winterval.engine :as e]
            [winterval.malli-specs :as ms]
            [winterval.model :as m]
            [winterval.nav :as nav]
            [winterval.timer :as t]
            [winterval.views :as v]
            [winterval.vocab :as voc]))

;; --- State & persistence -----------------------------------------------------

(def storage-key "winterval/athlete")
(def undo-depth 30)
(def toast-ms 6000)

(defn- valid? [x] (ms/validate ::ms/athlete x))

(defn- upgrade
  "Bring older saves up to date:
  - :log/extra-sets (on top of the prescription) becomes :log/sets, the sets
    actually done;
  - Failed is gone: it and an old Partial become Partial with the sets they
    counted before, none, until adjusted;
  - full get-ups in the current plan follow the catalog's timing (they were
    sets with rest, now every minute). Logs and earlier plans keep theirs."
  [athlete]
  (-> (walk/postwalk (fn [x]
                       (if-not (and (map? x) (:log/outcome x))
                         x
                         (let [n (:log/extra-sets x)]
                           (cond-> (dissoc x :log/extra-sets)
                             n (assoc :log/sets (+ n (get-in x [:log/rx :rx/sets])))
                             (#{:partial :failed} (:log/outcome x))
                             (-> (assoc :log/outcome :partial)
                                 (update :log/sets #(or % 0)))))))
                     athlete)
      (update-in [:athlete/cycle :cycle/tracks] update-vals
                 (fn [t] (if (= :kb/get-up (:track/exercise t))
                           (assoc t :track/timing (get-in m/exercises [:kb/get-up :exercise/program :program/timing]))
                           t)))))

(defn load-athlete
  "Stored athlete, or the defaults. Never drops unreadable data silently:
  it comes back as :unreadable so Settings can offer it for copying."
  []
  (let [raw    (try (.getItem js/localStorage storage-key) (catch :default _ nil))
        parsed (try (some-> raw reader/read-string upgrade) (catch :default _ nil))]
    (cond
      (nil? raw)      {:athlete m/athlete :new? true}
      (valid? parsed) {:athlete (update parsed :athlete/prefs #(or % (:athlete/prefs m/athlete)))}
      :else           {:athlete m/athlete :unreadable raw})))

(def backed-up-key
  "The day of the last backup, kept apart from the athlete so restoring a
  backup or undoing never changes it."
  "winterval/backed-up")

(defn load-backed-up []
  (let [d (try (.getItem js/localStorage backed-up-key) (catch :default _ nil))]
    (when (ms/validate ::ms/backed-up d) d)))

(defn url-place
  "The place (winterval.nav) a URL names: ?tab= and &edit=plan."
  [url]
  (let [ps (.-searchParams (js/URL. url (.-href js/location)))]
    (nav/from-params (.get ps "tab") (.get ps "edit"))))

(defn initial-tab [] (:tab (url-place (.-href js/location))))

(defn- build-meta
  "Attribute `attr` of the build <meta> `bb release` fills into index.html."
  [attr]
  (some-> (js/document.querySelector "meta[name=winterval-build]") (.getAttribute attr)))

(defn build-id
  "The build as Settings shows it, hash and date; \"dev\" otherwise."
  []
  (or (build-meta "content") "dev"))

(defn build-v
  "The build's hash: the ?v= that names the service worker's cache."
  []
  (or (build-meta "data-v") "dev"))

(def welcome-start
  "The first-run steps' empty answers: shown when the phone has no saved
  data, view state only until Start."
  {:step 0 :bells [] :fams [] :days []})

(defonce !state
  (atom (let [{:keys [athlete unreadable new?]} (load-athlete)] (cond-> {:athlete athlete :tab (initial-tab) :now (js/Date.now) :undo () :rev 0 :build (build-id) :backup/last (load-backed-up)} new? (assoc :welcome welcome-start) unreadable (assoc :unreadable unreadable :toast {:text (str "Saved data couldn't be read, so the app started fresh. Your old data is in " (voc/path :settings :unreadable) ".") :until (+ (js/Date.now) 20000)})))))

(defn save! [athlete]
  (try (.setItem js/localStorage storage-key (pr-str athlete)) nil
       (catch :default _
         (str "Couldn't save on this phone (storage full or blocked). Copy a backup from " (voc/path :settings :backup) "."))))

;; --- Backups -----------------------------------------------------------------

(defn backup-file
  "The backup text as a file named for today. The text is EDN, not JSON, so
  it goes as plain text: one of the types Chrome's share sheet accepts."
  [athlete]
  (js/File. #js [(pr-str athlete)] (str "winterval-backup-" (v/local-date (js/Date.now)) ".txt")
            #js {:type "text/plain"}))

(declare run-actions!)

(defn- download! [file]
  (let [url (js/URL.createObjectURL file)
        a   (js/document.createElement "a")]
    (set! (.-href a) url)
    (set! (.-download a) (.-name file))
    (.appendChild js/document.body a)
    (.click a)
    (.remove a)
    (js/setTimeout #(js/URL.revokeObjectURL url) 1000)))

(defn- share-backup!
  "The share sheet with the backup file (Drive, email, ...) where the
  browser can share files; a download otherwise. Cancelling the sheet is
  not an error and records nothing."
  [athlete]
  (let [file     (backup-file athlete)
        ^js nav  js/navigator]
    (if (and (.-canShare nav) (.canShare nav #js {:files #js [file]}))
      (-> (.share nav #js {:files #js [file] :title "winterval backup"})
          (.then #(run-actions! [[:backup/done :shared]]))
          (.catch (fn [^js err]
                    (when (not= "AbortError" (.-name err))
                      (download! file)
                      (run-actions! [[:backup/done :downloaded]])))))
      (do (download! file)
          (js/setTimeout #(run-actions! [[:backup/done :downloaded]]) 0)))))

(defn- copy-backup! [athlete]
  (if-let [^js c (.-clipboard js/navigator)]
    (-> (.writeText c (pr-str athlete))
        (.then #(run-actions! [[:backup/done :copied]]))
        (.catch #(run-actions! [[:backup/failed]])))
    (js/setTimeout #(run-actions! [[:backup/failed]]) 0)))

(defn- read-backup-file!
  "The chosen file's text into the restore box, as if pasted: Restore
  applies it."
  [^js input]
  (when-let [^js f (some-> input .-files (aget 0))]
    (-> (.text f)
        (.then #(run-actions! [[:import/draft %]]))
        (.catch #(run-actions! [[:import/draft ""] [:import]])))
    ;; choosing the same file again still fires a change
    (set! (.-value input) "")))

;; --- Feedback: beep, vibrate, keep screen on ----------------------------------

(defonce !audio (atom nil))

(defn- audio!
  "The shared AudioContext, resumed. Call it from a tap first: phones only
  let a page start sound after a user gesture."
  []
  (try
    (let [ctx (or @!audio (reset! !audio (js/AudioContext.)))]
      (when (= "suspended" (.-state ctx)) (.resume ctx))
      ctx)
    (catch :default _ nil)))

(defn beep!
  "A tone of `ms` at `freq` Hz with a quick fade (no click), plus a buzz of
  the same length; each only if its preference is on."
  ([ms freq] (beep! ms freq "sine"))
  ([ms freq wave]
   (let [{:keys [sound? vibrate?]} (get-in @!state [:athlete :athlete/prefs])]
     (when-let [ctx (and sound? (audio!))]
       (try
         (let [osc  (.createOscillator ctx)
               gain (.createGain ctx)
               t0   (.-currentTime ctx)
               t1   (+ t0 (/ ms 1000))]
           (set! (.-type osc) wave)
           (set! (.. osc -frequency -value) freq)
           (.setValueAtTime (.-gain gain) 0.6 t0)
           (.exponentialRampToValueAtTime (.-gain gain) 0.001 t1)
           (.connect osc gain) (.connect gain (.-destination ctx))
           (.start osc t0) (.stop osc t1))
         (catch :default _ nil)))
     (when (and vibrate? (.-vibrate js/navigator)) (.vibrate js/navigator ms)))))

(defn play-cue!
  "Lead-in ticks are lower than the ticks before a set or rest ends, so the
  two counts sound different; go and finish are longer tones."
  [c]
  (case c
    :lead-tick (beep! 60 1000 "triangle")
    :end-tick  (beep! 60 1500 "triangle")
    :go        (beep! 300 880)
    :finish    (beep! 700 440)
    nil))

(defonce !wake (atom nil))

(defn wake-lock!
  "Keep the screen on while a timer runs, or let it sleep. The browser drops
  the lock whenever the page is hidden; its release event then clears
  `!wake`, so `_wake-on-return` can ask again. A lock granted after the timer
  stopped is let go at once."
  [on?]
  (if on?
    (when-let [wl (and (nil? @!wake) (.-wakeLock js/navigator))]
      (-> (.request wl "screen")
          (.then (fn [s]
                   (if-not (:timer @!state)
                     (.release s)
                     (do (reset! !wake s)
                         (.addEventListener s "release"
                                            #(when (identical? s @!wake) (reset! !wake nil)))))))
          (.catch (fn [_]))))
    (when-let [l @!wake] (reset! !wake nil) (.release l))))

(defonce _wake-on-return
  ;; Back in the app mid-timer: the lock was dropped while it was hidden.
  (.addEventListener js/document "visibilitychange"
                     #(when (and (= "visible" js/document.visibilityState) (:timer @!state))
                        (wake-lock! true))))

;; --- Action helpers ----------------------------------------------------------

(defn today-date
  "Local YYYY-MM-DD, not UTC."
  []
  (v/local-date (js/Date.now)))

(defn- toast
  ([state text] (toast state text true))
  ([state text undo?]
   (assoc state :toast {:text text :undo? undo? :until (+ (js/Date.now) toast-ms)})))

(defn- slot [state track-id]
  (let [{:keys [session slots]} (e/today (v/cycle* state) m/exercises (v/log* state))]
    (assoc (some #(when (= track-id (get-in % [:track :track/id])) %) slots)
           :session session)))

(defn- next-step-text [{:keys [kind rx]}]
  (case kind
    :advance       (str "Next time: " (e/fmt-rx rx) ".")
    :hold          (str "Next time: " (e/fmt-rx rx) " again, the top of this cycle.")
    :repeat        (str "Next time repeats " (e/fmt-rx rx) ".")
    :follows-light "Next heavy session is set after your light day."))

(defn- track-label [cycle id]
  (let [t (e/track cycle id)]
    (str (:exercise/name (m/exercises (:track/exercise t))) " " (name (:track/role t)))))

;; --- Actions -----------------------------------------------------------------

(defn- drop-nth [v i] (into (subvec v 0 i) (subvec v (inc i))))

(defn- new-lift
  "A lift for the plan editor to add: the main variation of the first main
  exercise not in the draft yet, on the two lightest bells you own."
  [state]
  (let [lifts (e/setup-lifts (:plan/draft state))
        used  (set (map (comp :exercise/family m/exercises :lift/exercise) lifts))
        ex    (or (some (fn [f] (when-not (used (:family/id f))
                                  (:exercise/id (first (:family/variations f)))))
                        m/families)
                  (first (remove (set (map :lift/exercise lifts)) m/exercise-order)))
        [l h] (sort (get-in state [:athlete :athlete/bells-kg]))]
    {:lift/exercise ex :lift/light-kg (or l 16) :lift/heavy-kg (or h 24)}))

(defn- spare-lifts
  "`n` lifts not in the draft yet, each different, for the shape picker to
  fill empty slots with."
  [state n]
  (loop [s state out []]
    (if (= n (count out))
      out
      (let [l (new-lift s)]
        (recur (update-in s [:plan/draft :setup/groups] conj {:setup/lifts [l] :setup/days []})
               (conj out l))))))

(defn- draft-shape
  "The shape picker's starting choice: the draft's number of training days
  and lifts per day, and its weekday layout when it is one of the offered."
  [draft]
  (let [gs (:setup/groups draft)
        n  (min 3 (max 1 (count gs)))]
    {:days   n
     :lifts  (min 3 (max 1 (apply max 1 (map (comp count :setup/lifts) gs))))
     :layout (or (first (keep-indexed (fn [i l] (when (= l (mapv :setup/days gs)) i)) (e/layouts n))) 0)}))

(defn- toggle-in
  "`v` with `x` taken out, or added at the end while it has fewer than `cap`."
  [v x cap]
  (cond (some #{x} v)    (vec (remove #{x} v))
        (< (count v) cap) (conj v x)
        :else             v))

(defn handle [state [action & args]]
  (case action
    :tab (assoc state :tab (get voc/tab-aliases (first args) (first args)))

    :log
    (let [[id outcome] args
          {:keys [session rx]} (slot state id)
          actual (e/actual-diff rx (get-in state [:actual/today id]))
          ;; sets picked before starting: logged as the sets done
          extra  (some-> (get-in state [:sets/today id]) (- (:rx/sets rx)))
          state' (-> state
                     (update-in [:athlete :athlete/log] conj
                                (cond-> {:log/date (today-date) :log/session session :log/track id
                                         :log/rx rx :log/outcome outcome}
                                  actual (assoc :log/actual actual)))
                     (cond-> (and extra (not (zero? extra)))
                       (update-in [:athlete :athlete/log] e/adjust-sets session id extra))
                     (update :actual/today dissoc id)
                     (update :sets/today dissoc id)
                     (dissoc :actual/open))
          cycle  (v/cycle* state')
          log    (v/log* state')
          step   (e/next-step cycle m/exercises log id)
          done?  (> (e/current-session cycle log) session)]
      (when (= id (get-in state [:timer :track])) (wake-lock! false))
      (-> state'
          (cond-> (= id (get-in state [:timer :track])) (dissoc :timer))
          ;; a finished session: the next one opens on its first lift
          (cond-> done? (-> (assoc :summary session) (dissoc :today/lift)))
          ;; otherwise stay on the lift just logged, to rate it; Next moves on
          (cond-> (not done?) (assoc :today/lift id))
          (toast (str (track-label cycle id) ": " (v/outcome-label outcome) ". "
                      (next-step-text step)))))

    :unlog (let [[id session] args]
             (-> state
                 (update-in [:athlete :athlete/log] e/unlog session id)
                 (dissoc :summary)
                 (toast (str (track-label (v/cycle* state) id) " reopened."))))

    ;; no toast: the field shows the note; ↶ takes it back
    :note (let [[id session text] args]
            (update-in state [:athlete :athlete/log] e/set-note session id text))

    ;; no toast: the row shows the pick; tapping it again clears it, ↶ takes it back
    :effort (let [[id session n] args]
              (update-in state [:athlete :athlete/log] e/set-effort session id n))

    ;; --- plan vs actual: another variation or bell for one session ---------
    ;; which picker is open on a card: [track-id :variation|:bell], or none
    :actual/open (let [target (vec args)]
                   (if (= target (:actual/open state))
                     (dissoc state :actual/open)
                     (assoc state :actual/open target)))

    ;; before logging it's view state, written into the entry by :log; once
    ;; logged it changes the entry (an undo step)
    :actual/set (let [[id session change] args
                      entry (some #(when (and (= session (:log/session %)) (= id (:log/track %))) %)
                                  (v/log* state))]
                  (-> (if entry
                        (update-in state [:athlete :athlete/log] e/set-actual session id change)
                        (let [{:keys [rx]} (slot state id)
                              d (e/actual-diff rx (merge (get-in state [:actual/today id]) change))]
                          (if d (assoc-in state [:actual/today id] d) (update state :actual/today dissoc id))))
                      (dissoc :actual/open)))

    ;; make today's variation or bell the plan's from now on, keeping progress
    :actual/to-plan
    (let [[id session] args
          entry  (some #(when (and (= session (:log/session %)) (= id (:log/track %))) %) (v/log* state))
          change (if entry (:log/actual entry) (get-in state [:actual/today id]))
          cycle  (v/cycle* state)
          t      (e/track cycle id)
          setup  (e/cycle-setup cycle)
          heavy? (= :heavy (:track/role t))
          setup' (update setup :setup/groups
                         (fn [gs]
                           (mapv (fn [g]
                                   (update g :setup/lifts
                                           (fn [ls]
                                             (mapv (fn [l]
                                                     (if (= (:track/exercise t) (:lift/exercise l))
                                                       (cond-> l
                                                         (:rx/exercise change) (assoc :lift/exercise (:rx/exercise change))
                                                         (:rx/kg change) (assoc (if heavy? :lift/heavy-kg :lift/light-kg)
                                                                                (:rx/kg change)))
                                                       l))
                                                   ls))))
                                 gs)))
          errs   (e/setup-errors m/exercises setup')
          {:keys [athlete kind]} (when (empty? errs)
                                   (e/change-plan m/exercises (:athlete state) setup' (today-date)))]
      (cond
        (seq errs)         (toast state (str "Can't change the plan: " (first errs)) false)
        (not= :lifts kind) (toast state (str "That would start a new plan. Use " (voc/path :weeks :change-plan) " for that.") false)
        :else              (-> state
                               (assoc :athlete athlete)
                               (update :actual/today dissoc id)
                               (dissoc :actual/open)
                               (toast "Plan changed from today on. Your progress is kept."))))

    ;; no toast: the stepper shows the new count and is its own reverse
    :adjust (let [[id session delta] args]
              (update-in state [:athlete :athlete/log] e/adjust-sets session id delta))

    :dismiss-summary (dissoc state :summary)

    :undo (if-let [prev (first (:undo state))]
            (-> state
                (assoc :athlete prev)
                (update :undo rest)
                (toast "Undone." false))
            (toast state "Nothing to undo." false))

    ;; Weeks' card for the week of the last logged lift: drops that entry. It
    ;; survives a reload, where ↶ doesn't; ↶ or the toast's Undo takes it back.
    :remove-last (if-let [entry (peek (v/log* state))]
                   (-> state
                       (update-in [:athlete :athlete/log] pop)
                       (toast (str "Removed " (track-label (v/cycle* state) (:log/track entry))
                                   " from " (:log/date entry) ".")))
                   state)

    :toast/dismiss (dissoc state :toast)

    ;; scrolls the week card into view: dispatch! does it after the render
    :week/reveal state

    ;; view-only selections: not part of the athlete, so never an undo step.
    ;; the week Weeks shows, as its Monday: the chart, the month calendar and
    ;; the week card all read it. The calendar's month follows it again.
    :week/select  (-> state
                      (assoc :week/selected (v/monday-of (first args)))
                      (dissoc :cal/month))
    ;; Weeks' chart card: the work chart or the month calendar
    :week/view    (assoc state :week/view (first args))

    ;; which of today's lifts is on screen
    :today/lift (assoc state :today/lift (first args))

    ;; sets for today, picked before logging; back at the plan it's dropped
    :sets/plan (let [[id delta] args
                     planned (:rx/sets (:rx (slot state id)))
                     n       (max 1 (+ (get-in state [:sets/today id] planned) delta))]
                 (if (= n planned)
                   (update state :sets/today dissoc id)
                   (assoc-in state [:sets/today id] n)))

    :timer/start (let [id  (first args)
                       n   (get-in state [:sets/today id])
                       rx  (cond-> (:rx (slot state id)) n (assoc :rx/sets n))
                       now (js/Date.now)]
                   (wake-lock! true)
                   (audio!)   ; unlock sound inside the tap; the lead-in ticks follow
                   (assoc state :now now :timer (t/start id rx now)))
    :timer/stop (do (wake-lock! false) (dissoc state :timer))
    ;; fixed-rest: a set (ladder) is finished -> start the rest clock.
    ;; Ignored during the lead-in: no set has started yet.
    :timer/set-done (let [now (js/Date.now)]
                      (if (= :lead-in (:phase (t/phase (:timer state) now)))
                        state
                        (-> state
                            (update-in [:timer :done] inc)
                            (assoc-in [:timer :start] now)
                            (assoc :now now))))

    :promote (let [{:athlete/keys [cycle log bells-kg]} (:athlete state)]
               (if-let [next (e/promote cycle bells-kg)]
                 (-> state
                     (update :athlete #(-> %
                                           (update :athlete/history (fnil conj [])
                                                   {:cycle cycle :log log :ended (today-date) :reason :completed})
                                           (assoc :athlete/cycle next :athlete/log [])))
                     (dissoc :summary)
                     (toast "New cycle started with heavier bells."))
                 state))

    ;; the bell picker computes the new list; it locks bells the plan
    ;; uses, and this guards it
    :bells/set (let [kgs     (vec (first args))
                     used    (set (map :track/kg (vals (:cycle/tracks (v/cycle* state)))))
                     missing (remove (set kgs) (sort used))]
                 (cond
                   (empty? kgs) state
                   (seq missing)
                   (-> state
                       (assoc-in [:errors :bells]
                                 (str (first missing) " kg is used by your current plan. "
                                      "Change that lift's bell on the Plan tab first, then remove it."))
                       (update :rev inc))
                   ;; each tap is reversed by the other button, so no toast
                   :else (-> state
                             (assoc-in [:athlete :athlete/bells-kg] kgs)
                             (update :errors dissoc :bells))))

    :set-rest (let [[ex secs] args
                    secs (js/parseInt secs)]
                (-> state
                    (update-in [:athlete :athlete/cycle :cycle/tracks] update-vals
                               #(cond-> %
                                  (and (= ex (:track/exercise %))
                                       (= :fixed-rest (get-in % [:track/timing :timing/type])))
                                  (assoc-in [:track/timing :timing/rest-s] secs)))
                    (toast (str (:exercise/name (m/exercises ex)) " rest set to " secs " s."))))

    :toggle-pref (let [k (first args)]
                   (-> state
                       (update-in [:athlete :athlete/prefs k] not)
                       (toast (str (v/pref-label k) " "
                                   (if (get-in state [:athlete :athlete/prefs k]) "off." "on.")))))

    :set-theme (let [t (first args)]
                 (-> state
                     (assoc-in [:athlete :athlete/prefs :theme] t)
                     (toast (str "Theme: " (v/theme-label t) "."))))

    ;; --- plan editor: the draft is view state; only :plan/save touches the athlete
    ;; always opens on the day cards, where any weekdays can be tapped;
    ;; first-run setup is the welcome steps, Shape › is there to rebuild
    :plan/edit   (let [draft (e/cycle-setup (v/cycle* state))]
                   (-> state
                       (assoc :plan/draft draft)
                       (dissoc :plan/open :plan/shape :plan/unsaved)
                       (update :errors dissoc :plan)))
    :plan/cancel (-> state (dissoc :plan/draft :plan/open :plan/shape :plan/unsaved) (update :errors dissoc :plan))
    ;; back with unsaved changes keeps the editor open; its footer says so
    :plan/unsaved (assoc state :plan/unsaved true)
    :plan/set-lift (let [[g i k v] args]
                     (assoc-in state [:plan/draft :setup/groups g :setup/lifts i k]
                               (cond (= k :lift/exercise) (keyword "kb" (name (keyword v)))
                                     (number? v)          v
                                     :else                (js/parseFloat v))))
    ;; --- shape picker: N days x M lifts on a weekday layout
    :plan/shape-open  (assoc state :plan/shape (draft-shape (:plan/draft state)))
    :plan/shape-close (dissoc state :plan/shape)
    :plan/shape-set   (let [[k v] args
                            shape (assoc (:plan/shape state) k v)]
                        ;; another number of days has other layouts
                        (assoc state :plan/shape (cond-> shape (= k :days) (assoc :layout 0))))
    :plan/shape-apply (let [{:keys [days lifts layout]} (:plan/shape state)]
                        (-> state
                            (update :plan/draft e/reshape (get-in e/layouts [days layout]) lifts
                                    (spare-lifts state (* days lifts)))
                            (dissoc :plan/shape :plan/open)
                            (update :errors dissoc :plan)))
    ;; a weekday chip on a training day's card: on, or off again
    :plan/toggle-day (let [[g wd] args
                           mine? (some #{wd} (get-in state [:plan/draft :setup/groups g :setup/days]))]
                       (-> state
                           (update :plan/draft e/assign-day wd (when-not mine? g))
                           (update :errors dissoc :plan)))
    ;; a new training day opens its first lift's pickers
    :plan/add-day (let [g (count (get-in state [:plan/draft :setup/groups]))]
                    (-> state
                        (update-in [:plan/draft :setup/groups] conj
                                   {:setup/lifts [(new-lift state)] :setup/days []})
                        (assoc :plan/open [:lift g 0])
                        (update :errors dissoc :plan)))
    :plan/remove-day (-> state
                         (update-in [:plan/draft :setup/groups] drop-nth (first args))
                         (dissoc :plan/open)
                         (update :errors dissoc :plan))
    ;; picking a main exercise selects its main variation (or the first one
    ;; not already in the plan)
    :plan/set-family (let [[g i fam] args
                           used (set (map :lift/exercise (e/setup-lifts (:plan/draft state))))
                           vars (map :exercise/id (:family/variations (m/family-index (keyword fam))))]
                       (assoc-in state [:plan/draft :setup/groups g :setup/lifts i :lift/exercise]
                                 (or (first (remove used vars)) (first vars))))
    ;; adding a lift opens its pickers right away
    :plan/add-lift (let [g (first args)
                         i (count (get-in state [:plan/draft :setup/groups g :setup/lifts]))]
                     (-> state
                         (update-in [:plan/draft :setup/groups g :setup/lifts] conj (new-lift state))
                         (assoc :plan/open [:lift g i])))
    :plan/remove-lift (let [[g i] args]
                        (-> state
                            (update-in [:plan/draft :setup/groups g :setup/lifts] drop-nth i)
                            (dissoc :plan/open)))
    ;; one lift open at a time; tapping it again (or nil) closes it
    :plan/open (let [target (first args)]
                 (if (or (nil? target) (= target (:plan/open state)))
                   (dissoc state :plan/open)
                   (assoc state :plan/open target)))
    :plan/save
    (let [draft (:plan/draft state)
          errs  (e/setup-errors m/exercises draft)]
      (if (seq errs)
        (assoc-in state [:errors :plan] errs)
        (let [{:keys [athlete kind]} (e/change-plan m/exercises (:athlete state) draft (today-date))
              archived? (> (count (:athlete/history athlete))
                           (count (get-in state [:athlete :athlete/history])))]
          (if (and archived?
                   (not (js/confirm (str "Start the new plan today? Your current plan and its "
                                         "history move to Earlier plans. You can undo this right after."))))
            state
            (-> state
                (assoc :athlete athlete)
                (dissoc :plan/draft :plan/open :plan/shape :plan/unsaved :summary :week/selected :cal/month)
                (update :errors dissoc :plan)
                (toast (case kind
                         :same "No changes to save."
                         :days "Training days updated. Your progress is kept."
                         :lifts "Plan updated. Your progress is kept."
                         :new  (if archived?
                                 (str "New plan started. Your previous plan is under " (voc/path :weeks :change-plan :earlier-plans) ".")
                                 "Plan updated."))))))))

    :work/metric  (assoc state :work/metric (first args))
    ;; the chart's span, and how far ‹ › paged it (weeks); a new span opens on today
    :work/range   (-> state (assoc :work/range (first args)) (dissoc :work/offset))
    :work/offset  (assoc state :work/offset (first args))
    :work/family  (assoc state :work/family (first args))
    :cal/month    (assoc state :cal/month (first args))
    ;; a workout card's (i): show or hide how to do the lift
    :card/help    (update state :help/open (fn [open] (let [open (or open #{}) id (first args)]
                                                        (if (open id) (disj open id) (conj open id)))))

    :reset (if (js/confirm "Delete all history and start over? You can undo this right after.")
             (-> state (assoc :athlete m/athlete :welcome welcome-start) (dissoc :summary) (toast "Everything reset."))
             state)

    ;; --- welcome: three taps-only steps on first run, then a plan
    :welcome/bell (update-in state [:welcome :bells] toggle-in (first args) 99)
    :welcome/fam  (update-in state [:welcome :fams] toggle-in (first args) 3)
    ;; a third weekday replaces the one picked first
    :welcome/day  (update-in state [:welcome :days]
                             #(let [v (toggle-in % (first args) 3)] (if (> (count v) 2) (subvec v 1) v)))
    :welcome/step (assoc-in state [:welcome :step] (first args))
    :welcome/skip (-> state (dissoc :welcome) (assoc :tab :today))
    :welcome/done
    (let [{:keys [bells fams days]} (:welcome state)
          lifts (mapv (fn [f] (let [fam (some #(when (= f (:family/id %)) %) m/families)]
                                [(:exercise/id (first (:family/variations fam))) (= :ballistic (:family/kind fam))]))
                      fams)
          kgs   (vec (sort bells))
          ath   (assoc (:athlete state) :athlete/bells-kg kgs)
          {:keys [athlete]} (e/change-plan m/exercises ath (e/starter-setup lifts days kgs) (today-date))]
      (-> state
          (assoc :athlete athlete :tab :today)
          (dissoc :welcome)
          (toast (str "Your plan is ready. Change it any time in " (voc/path :weeks :change-plan) "."))))

    ;; the restore box: nothing changes until Restore (:import)
    :import/draft (-> state
                      (assoc :import/draft (first args))
                      (update :errors dissoc :import))
    :import (let [x (try (upgrade (reader/read-string (:import/draft state ""))) (catch :default _ nil))]
              (if (valid? x)
                (-> state
                    (assoc :athlete x)
                    (dissoc :import/draft)
                    (update :errors dissoc :import)
                    (toast "Backup restored."))
                (assoc-in state [:errors :import]
                          (str "That isn't a winterval backup. Copy the whole text from " (voc/path :settings :backup)
                               " on the old phone, starting with {."))))

    :import-file (do (read-backup-file! (first args)) state)

    ;; side effects only; :backup/done records it once it has happened
    :backup/share (do (share-backup! (:athlete state)) state)
    :backup/copy  (do (copy-backup! (:athlete state)) state)

    ;; not part of the athlete: no undo step, and a restore leaves it alone
    :backup/done (let [d (today-date)]
                   (try (.setItem js/localStorage backed-up-key d) (catch :default _ nil))
                   (-> state
                       (assoc :backup/last d)
                       (toast (case (first args)
                                :shared     "Backup shared."
                                :downloaded "Backup file saved to Downloads."
                                :copied     "Backup copied. Paste it somewhere safe.")
                              false)))
    :backup/failed (toast state "Couldn't copy. Select the text in the box and copy it by hand." false)
    state))

(defn- interpolate [dom-event actions]
  (walk/postwalk #(case %
                    :event/target.value (.. dom-event -target -value)
                    :event/target       (.-target dom-event)
                    %)
                 actions))

(defn- apply-actions
  "The state after `actions`; any change to the athlete becomes one undo
  step. A run of set adjustments on one lift is a single step, so Undo takes
  back the whole run rather than one tap."
  [before actions]
  (let [after    (reduce handle before actions)
        [a id s] (first actions)
        adjusting (when (and (= :adjust a) (= 1 (count actions))) [id s])]
    (cond-> (assoc after :adjusting adjusting)
      (and (not= (:athlete before) (:athlete after))
           (not-any? #(= :undo (first %)) actions)
           (not (and adjusting (= adjusting (:adjusting before)))))
      (update :undo #(take undo-depth (cons (:athlete before) %))))))

;; --- History: the back gesture steps through tabs and closes Change plan ---
;; Each entry's URL is its place (winterval.nav); its state remembers the
;; place it was pushed from, so closing the editor can go back to it.

(defn- place-url [place]
  (str (.-pathname js/location) (nav/search place)))

(defn- entry-prev []
  (some-> (.-state js/history) (unchecked-get "prev") reader/read-string))

(defn- record-history!
  "The history entry for a move made in the app; see nav/step."
  [before after]
  (let [b (nav/place before)
        a (nav/place after)]
    (when-let [[op place] (nav/step (entry-prev) b a)]
      (case op
        :back    (.back js/history)
        :replace (.replaceState js/history (.-state js/history) "" (place-url place))
        :push    (.pushState js/history #js {"prev" (pr-str b)} "" (place-url place))))))

(defn- draft-dirty?
  "Whether Change plan holds changes Save would keep."
  [state]
  (boolean (when-let [draft (:plan/draft state)]
             (not= draft (e/cycle-setup (v/cycle* state))))))

(defn- on-navigate
  "Navigation API: back or forward that would drop unsaved plan changes is
  cancelled where Chrome allows it (after a tap), so the editor stays open.
  Otherwise on-popstate keeps it open."
  [^js ev]
  (let [state @!state
        here  (nav/place state)]
    (when (and (= "traverse" (.-navigationType ev))
               (.-cancelable ev)
               (.. ev -destination -sameDocument)
               (nav/keeps-plan? here (url-place (.. ev -destination -url)) (draft-dirty? state)))
      (.preventDefault ev)
      (swap! !state apply-actions (nav/traverse here (url-place (.. ev -destination -url)) true)))))

(defn- on-popstate
  "Back or forward landed on another entry: show its place. Never pushes."
  [_]
  (let [state   @!state
        actions (nav/traverse (nav/place state) (url-place (.-href js/location)) (draft-dirty? state))]
    (when (seq actions)
      (swap! !state apply-actions actions))))

(defn run-actions!
  "Apply actions (see apply-actions) and record a move to another tab, or
  into or out of Change plan, in the browser history."
  [actions]
  (let [[before after] (swap-vals! !state apply-actions actions)]
    (record-history! before after)))

(defn dispatch!
  "Runs a DOM event's actions. One with [:week/reveal] then scrolls the week
  card into view, smoothly, once rendered, unless it already shows: off
  screen is under the tab bar with less than about 6rem showing, or above
  the top bar.

  A click on a link (the tab bar) is the app's to handle: no page load. With
  Ctrl, Shift or the like it's the browser's (a new tab or window)."
  [{:replicant/keys [dom-event]} actions]
  (let [^js ev dom-event
        link?  (= "A" (some-> ev .-currentTarget .-tagName))]
    (when-not (and link? (or (.-ctrlKey ev) (.-metaKey ev) (.-shiftKey ev) (.-altKey ev)))
      ;; links (the tab bar) and form submits (the welcome steps) stay in the app
      (when (or link? (= "submit" (.-type ev))) (.preventDefault ev))
      (run-actions! (interpolate dom-event actions))))
  (when (some #(= :week/reveal (first %)) actions)
    (js/requestAnimationFrame
     (fn []
       (when-let [el (js/document.getElementById "week-card")]
         (let [r (.getBoundingClientRect el)]
           (when (or (> (.-top r) (- js/innerHeight 176)) (< (.-bottom r) 160))
             (.scrollIntoView el #js {:behavior "smooth" :block "start"}))))))))

;; --- Keyboard shortcuts ------------------------------------------------------

(defn- first-open-slot
  "The unlogged lift keys act on: the one on screen, else the first."
  [state]
  (let [open (remove :entry (:slots (e/today (v/cycle* state) m/exercises (v/log* state))))]
    (or (some #(when (= (:today/lift state) (:track/id (:track %))) %) open)
        (first open))))

(defn key->actions [state ^js ev]
  (let [k     (.-key ev)
        mod?  (or (.-ctrlKey ev) (.-metaKey ev))
        id    (some-> (first-open-slot state) :track :track/id)
        timer (:timer state)]
    (cond
      (and mod? (= k "z"))                [[:undo]]
      mod?                                nil
      (v/tab-keys k)                      [[:tab (v/tab-keys k)]]
      (= k "?")                           [[:tab :guide]]
      (= k "u")                           [[:undo]]
      ;; on Today a running timer's <dialog> takes Esc itself: a close
      ;; request, which stops the timer (:on :close), as the back gesture does
      (= k "Escape")                      (cond (and timer (= :today (:tab state))) nil
                                                timer [[:timer/stop]]
                                                (:summary state) [[:dismiss-summary]]
                                                (:toast state) [[:toast/dismiss]])
      (not= :today (:tab state))          nil
      (:summary state)                    (when (= k "Enter") [[:dismiss-summary]])
      (nil? id)                           nil
      (= k " ")                           (cond (nil? timer) [[:timer/start id]]
                                                (= :fixed-rest (:mode timer)) [[:timer/set-done]])
      (= k "d")                           [[:log id :done]])))

(defn on-key [^js ev]
  (let [tag (some-> (.-target ev) .-tagName str/lower-case)]
    (when-not (#{"input" "textarea" "select"} tag)
      (when-let [actions (key->actions @!state ev)]
        (.preventDefault ev)
        (run-actions! actions)))))

;; --- Ticks: timer beeps, toast expiry ----------------------------------------

(def toast-grace-ms 1500)

(defn- toast-held?
  "Focus, or a mouse pointer, is on the toast (MWG persistent-toast: pause
  dismissal while focus is inside). A touch screen leaves :hover on whatever
  was tapped last, so hover counts only where the device can hover."
  []
  (when-let [el (js/document.querySelector "[data-toast]")]
    (or (.contains el js/document.activeElement)
        (and (.-matches (js/matchMedia "(hover: hover)")) (.matches el ":hover")))))

(defn tick!
  "Every 250 ms. A toast goes once its time is up, unless it is held: then it
  stays, and goes a moment after it's let go (:hold)."
  []
  (let [{:keys [timer toast]} @!state
        now (js/Date.now)]
    (when (and toast (> now (max (:until toast) (:hold toast 0))))
      (if (toast-held?)
        (swap! !state assoc-in [:toast :hold] (+ now toast-grace-ms))
        (swap! !state dissoc :toast)))
    (when timer
      (let [{:keys [timer now]} (swap! !state assoc :now (js/Date.now))
            ph (t/phase (dissoc timer :phase) now)]
        (when (not= ph (:phase timer))
          (play-cue! (t/cue (:phase timer) ph))
          (swap! !state assoc-in [:timer :phase] ph))))))

;; --- Boot --------------------------------------------------------------------

(defonce el (js/document.getElementById "app"))

(defonce dark-mq (some-> js/window .-matchMedia (.call js/window "(prefers-color-scheme: dark)")))

(defn- apply-theme!
  "The .dark class on <html> and the browser bar's colour, from the
  theme setting; Match phone follows the phone's own
  setting. The bar's two colours are the theme-color meta's data-dark and
  data-light in index.html. index.html's inline script does the same
  before the first paint: keep the two in step."
  [state]
  (let [dark? (case (get-in state [:athlete :athlete/prefs :theme] :dark)
                :light false
                :auto  (boolean (some-> dark-mq .-matches))
                true)]
    (.toggle (.-classList js/document.documentElement) "dark" dark?)
    (when-let [m (js/document.querySelector "meta[name=theme-color]")]
      (.setAttribute m "content" (.getAttribute m (if dark? "data-dark" "data-light"))))))

(defn render! [state]
  (apply-theme! state)
  (r/render el (v/app state)))

(defn ^:dev/after-load reload! [] (render! @!state))

(defn- request-persist!
  "Ask the browser not to clear this app's storage under space pressure.
  Only exists over HTTPS; Settings shows the answer."
  []
  (when-let [s (some-> js/navigator .-storage)]
    (when (.-persist s)
      (-> (.persist s)
          (.then #(swap! !state assoc :storage/persisted (boolean %)))
          (.catch (fn [_]))))))

(def timer-key
  "The running timer, kept apart from the athlete so it never enters a
  backup or an undo step: there while a timer runs, gone once it stops."
  "winterval/timer")

(defn- save-timer! [timer]
  (try (if timer
         (.setItem js/localStorage timer-key (pr-str (dissoc timer :phase)))
         (.removeItem js/localStorage timer-key))
       (catch :default _ nil)))

(defn- resume-timer
  "`state` with the timer saved before the app closed, while it still runs
  (timer/resume) and its lift is still on today's list."
  [state]
  (let [raw (try (.getItem js/localStorage timer-key) (catch :default _ nil))
        t   (try (some-> raw reader/read-string) (catch :default _ nil))
        t   (when (ms/validate ::ms/timer t) (t/resume t (js/Date.now)))]
    (if (and t (:track (slot state (:track t))))
      (assoc state :timer t)
      state)))

(defn init []
  (r/set-dispatch! dispatch!)
  (swap! !state resume-timer)
  (when (:timer @!state) (wake-lock! true))
  (add-watch !state ::render
             (fn [_ _ old new]
               (when (not= (dissoc (:timer old) :phase) (dissoc (:timer new) :phase))
                 (save-timer! (:timer new)))
               (if (not= (:athlete old) (:athlete new))
                 (if-let [err (save! (:athlete new))]
                   (swap! !state assoc :toast {:text err :until (+ (js/Date.now) 20000)})
                   (render! new))
                 (render! new))))
  (.addEventListener js/document "keydown" on-key)
  ;; history: this entry gets the URL of where the app opened (old tab
  ;; names become the new one); ?tab=stats&edit=plan opens Change plan
  (let [place (url-place (.-href js/location))]
    (when (:plan? place) (swap! !state apply-actions [[:plan/edit]]))
    (.replaceState js/history (.-state js/history) "" (place-url (nav/place @!state))))
  (.addEventListener js/window "popstate" on-popstate)
  (some-> (.-navigation js/window) (.addEventListener "navigate" on-navigate))
  (some-> dark-mq (.addEventListener "change" #(render! @!state)))
  (request-persist!)
  (js/setInterval tick! 250)
  (when (.-serviceWorker js/navigator)
    ;; the build's hash in the URL: sw.js names its cache after it, and a
    ;; new build's URL makes the browser install the new worker
    (-> (.register (.-serviceWorker js/navigator) (str "sw.js?v=" (build-v)))
        (.catch (fn [_]))))
  (render! @!state))
