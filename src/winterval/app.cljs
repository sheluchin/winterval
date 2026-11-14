(ns winterval.app
  (:require [cljs.reader :as reader]
            [clojure.string :as str]
            [clojure.walk :as walk]
            [replicant.dom :as r]
            [winterval.engine :as e]
            [winterval.malli-specs :as ms]
            [winterval.model :as m]
            [winterval.timer :as t]
            [winterval.views :as v]))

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
    counted before, none, until adjusted."
  [athlete]
  (walk/postwalk (fn [x]
                   (if-not (and (map? x) (:log/outcome x))
                     x
                     (let [n (:log/extra-sets x)]
                       (cond-> (dissoc x :log/extra-sets)
                         n (assoc :log/sets (+ n (get-in x [:log/rx :rx/sets])))
                         (#{:partial :failed} (:log/outcome x))
                         (-> (assoc :log/outcome :partial)
                             (update :log/sets #(or % 0)))))))
                 athlete))

(defn load-athlete
  "Stored athlete, or the defaults. Never drops unreadable data silently:
  it comes back as :unreadable so Settings can offer it for copying."
  []
  (let [raw    (try (.getItem js/localStorage storage-key) (catch :default _ nil))
        parsed (try (some-> raw reader/read-string upgrade) (catch :default _ nil))]
    (cond
      (nil? raw)      {:athlete m/athlete}
      (valid? parsed) {:athlete (update parsed :athlete/prefs #(or % (:athlete/prefs m/athlete)))}
      :else           {:athlete m/athlete :unreadable raw})))

(defn initial-tab []
  (let [t (some-> (js/URLSearchParams. (.-search js/location)) (.get "tab") keyword)]
    (if (v/screens t) t :today)))

(defn build-id
  "The release stamp `bb release` writes into index.html; \"dev\" otherwise."
  []
  (or (some-> (js/document.querySelector "meta[name=winterval-build]") (.getAttribute "content"))
      "dev"))

(defonce !state
  (atom (let [{:keys [athlete unreadable]} (load-athlete)]
          (cond-> {:athlete athlete :tab (initial-tab) :now (js/Date.now) :undo () :rev 0
                   :build (build-id)}
            unreadable (assoc :unreadable unreadable
                              :toast {:text "Saved data couldn't be read, so the app started fresh. Your old data is in Settings → Unreadable data."
                                      :until (+ (js/Date.now) 20000)})))))

(defn save! [athlete]
  (try (.setItem js/localStorage storage-key (pr-str athlete)) nil
       (catch :default _
         "Couldn't save on this phone (storage full or blocked). Copy a backup from Settings → Backup.")))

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

(defn wake-lock! [on?]
  (if on?
    (when-let [wl (.-wakeLock js/navigator)]
      (-> (.request wl "screen") (.then #(reset! !wake %)) (.catch (fn [_]))))
    (when-let [l @!wake] (.release l) (reset! !wake nil))))

;; --- Action helpers ----------------------------------------------------------

(defn today-date
  "Local YYYY-MM-DD (en-CA formats dates that way); not UTC."
  []
  (.toLocaleDateString (js/Date.) "en-CA"))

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

(defn- parse-bells [s]
  (let [tokens (remove str/blank? (str/split (str s) #"[,\s]+"))
        parsed (map (fn [t] [t (js/parseFloat t)]) tokens)
        bad    (keep (fn [[t n]] (when-not (and (js/isFinite n) (pos? n)) t)) parsed)]
    (cond
      (empty? tokens) {:error "Enter at least one bell weight, e.g. 16, 24, 32."}
      (seq bad)       {:error (str "Couldn't read “" (first bad) "”. Use numbers in kg separated by commas, e.g. 16, 24, 32.")}
      :else           {:kgs (vec (sort (distinct (map second parsed))))})))

;; --- Actions -----------------------------------------------------------------

(defn handle [state [action & args]]
  (case action
    :tab (assoc state :tab (first args))

    :log
    (let [[id outcome] args
          {:keys [session rx]} (slot state id)
          state' (update-in state [:athlete :athlete/log] conj
                            {:log/date (today-date) :log/session session :log/track id
                             :log/rx rx :log/outcome outcome})
          cycle  (v/cycle* state')
          log    (v/log* state')
          step   (e/next-step cycle m/exercises log id)
          done?  (> (e/current-session cycle log) session)]
      (when (= id (get-in state [:timer :track])) (wake-lock! false))
      (-> state'
          (cond-> (= id (get-in state [:timer :track])) (dissoc :timer))
          (cond-> done? (assoc :summary session))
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

    :remove-last (if-let [entry (peek (v/log* state))]
                   (-> state
                       (update-in [:athlete :athlete/log] pop)
                       (toast (str "Removed " (track-label (v/cycle* state) (:log/track entry))
                                   " from " (:log/date entry) ".")))
                   state)

    :toast/dismiss (dissoc state :toast)

    :timer/start (let [id  (first args)
                       rx  (:rx (slot state id))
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

    :set-bells (let [{:keys [kgs error]} (parse-bells (first args))
                     used    (set (map :track/kg (vals (:cycle/tracks (v/cycle* state)))))
                     missing (remove (set kgs) (sort used))]
                 (cond
                   error (-> state (assoc-in [:errors :bells] error) (update :rev inc))
                   (seq missing)
                   (-> state
                       (assoc-in [:errors :bells]
                                 (str (first missing) " kg is used by your current plan. "
                                      "Change that lift's bell on the Plan tab first, then remove it."))
                       (update :rev inc))
                   :else (-> state
                             (assoc-in [:athlete :athlete/bells-kg] kgs)
                             (update :errors dissoc :bells)
                             (toast (str "Bells saved: " (str/join ", " kgs) " kg.")))))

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

    :plan/toggle-past (update state :plan/show-past? not)

    ;; --- plan editor: the draft is view state; only :plan/save touches the athlete
    :plan/edit   (-> state
                     (assoc :plan/draft (e/cycle-setup (v/cycle* state)))
                     (update :errors dissoc :plan))
    :plan/cancel (-> state (dissoc :plan/draft) (update :errors dissoc :plan))
    :plan/set-lift (let [[i k v] args]
                     (assoc-in state [:plan/draft :setup/lifts i k]
                               (if (= k :lift/exercise) (keyword "kb" (name (keyword v))) (js/parseFloat v))))
    ;; picking a main exercise selects its main variation (or the first one
    ;; not already in the plan)
    :plan/set-family (let [[i fam] args
                           used (set (map :lift/exercise (get-in state [:plan/draft :setup/lifts])))
                           vars (map :exercise/id (:family/variations (m/family-index (keyword fam))))]
                       (assoc-in state [:plan/draft :setup/lifts i :lift/exercise]
                                 (or (first (remove used vars)) (first vars))))
    :plan/add-lift (let [lifts (get-in state [:plan/draft :setup/lifts])
                         used  (set (map (comp :exercise/family m/exercises :lift/exercise) lifts))
                         ex    (or (some (fn [f] (when-not (used (:family/id f))
                                                   (:exercise/id (first (:family/variations f)))))
                                         m/families)
                                   (first (remove (set (map :lift/exercise lifts)) m/exercise-order)))
                         [l h] (sort (get-in state [:athlete :athlete/bells-kg]))]
                     (update-in state [:plan/draft :setup/lifts] conj
                                {:lift/exercise ex :lift/light-kg (or l 16) :lift/heavy-kg (or h 24)}))
    :plan/remove-lift (let [i (first args)]
                        (update-in state [:plan/draft :setup/lifts]
                                   #(into (subvec % 0 i) (subvec % (inc i)))))
    :plan/set-day (let [[i d] args] (assoc-in state [:plan/draft :setup/days i] (keyword d)))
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
                                         "history move to Plan history. You can undo this right after."))))
            state
            (-> state
                (assoc :athlete athlete)
                (dissoc :plan/draft :summary :cal/selected :chart/week)
                (update :errors dissoc :plan)
                (toast (case kind
                         :same "No changes to save."
                         :days "Training days updated. Your progress is kept."
                         :new  (if archived?
                                 "New plan started. Your previous plan is in Plan history."
                                 "Plan updated."))))))))

    ;; view-only selections: not part of the athlete, so never an undo step
    :chart/select (assoc state :chart/week (first args))
    :work/select  (assoc state :work/week (first args))
    :cal/select   (assoc state :cal/selected (first args))

    :reset (if (js/confirm "Delete all history and start over? You can undo this right after.")
             (-> state (assoc :athlete m/athlete) (dissoc :summary) (toast "Everything reset."))
             state)

    :import (let [x (try (upgrade (reader/read-string (first args))) (catch :default _ nil))]
              (if (valid? x)
                (-> state (assoc :athlete x) (update :errors dissoc :import) (toast "Backup restored."))
                (assoc-in state [:errors :import]
                          "That isn't a winterval backup. Copy the whole text from Backup on the old phone, starting with {.")))
    state))

(defn- interpolate [dom-event actions]
  (walk/postwalk #(if (= % :event/target.value) (.. dom-event -target -value) %) actions))

(defn run-actions!
  "Apply actions; any change to the athlete becomes one undo step. A run of
  set adjustments on one lift is a single step, so Undo takes back the whole
  run rather than one tap."
  [actions]
  (swap! !state
         (fn [before]
           (let [after    (reduce handle before actions)
                 [a id s] (first actions)
                 adjusting (when (and (= :adjust a) (= 1 (count actions))) [id s])]
             (cond-> (assoc after :adjusting adjusting)
               (and (not= (:athlete before) (:athlete after))
                    (not-any? #(= :undo (first %)) actions)
                    (not (and adjusting (= adjusting (:adjusting before)))))
               (update :undo #(take undo-depth (cons (:athlete before) %))))))))

(defn dispatch! [{:replicant/keys [dom-event]} actions]
  (run-actions! (interpolate dom-event actions)))

;; --- Keyboard shortcuts ------------------------------------------------------

(defn- first-open-slot [state]
  (->> (:slots (e/today (v/cycle* state) m/exercises (v/log* state)))
       (remove :entry)
       first))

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
      (= k "Escape")                      (cond timer [[:timer/stop]]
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

(defn tick! []
  (let [{:keys [timer toast]} @!state]
    (when (and toast (> (js/Date.now) (:until toast)))
      (swap! !state dissoc :toast))
    (when timer
      (let [{:keys [timer now]} (swap! !state assoc :now (js/Date.now))
            ph (t/phase (dissoc timer :phase) now)]
        (when (not= ph (:phase timer))
          (play-cue! (t/cue (:phase timer) ph))
          (swap! !state assoc-in [:timer :phase] ph))))))

;; --- Boot --------------------------------------------------------------------

(defonce el (js/document.getElementById "app"))

(defn render! [state] (r/render el (v/app state)))

(defn ^:dev/after-load reload! [] (render! @!state))

(defn init []
  (r/set-dispatch! dispatch!)
  (add-watch !state ::render
             (fn [_ _ old new]
               (if (not= (:athlete old) (:athlete new))
                 (if-let [err (save! (:athlete new))]
                   (swap! !state assoc :toast {:text err :until (+ (js/Date.now) 20000)})
                   (render! new))
                 (render! new))))
  (.addEventListener js/document "keydown" on-key)
  (js/setInterval tick! 250)
  (when (.-serviceWorker js/navigator)
    (-> (.register (.-serviceWorker js/navigator) "sw.js") (.catch (fn [_]))))
  (render! @!state))
