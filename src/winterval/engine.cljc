(ns winterval.engine
  "Pure functions over winterval data. Runs on JVM, bb and in the browser.
  gspecs refer to winterval.malli-specs."
  (:require [clojure.string :as str]
            [com.fulcrologic.guardrails.malli.core :refer [>defn >defn- =>]]
            [winterval.malli-specs :as ms]
            [winterval.vocab :as v]))

;; --- Arithmetic --------------------------------------------------------------

(>defn reps-per-side
  "Reps one side does: sets x the sum of the rungs."
  [{:keys [sets rungs]}]
  [::ms/shape => nat-int?]
  (* sets (reduce + rungs)))

(>defn total-reps
  "All reps; alternating lifts count both sides."
  [sided shape]
  [::ms/sided ::ms/shape => nat-int?]
  (cond-> (reps-per-side shape) (= sided :alternating) (* 2)))

(>defn work-kg
  "Total kg moved: Wildman's 'work capacity' (kg x sets x reps)."
  [sided kg shape]
  [::ms/sided ::ms/kg ::ms/shape => number?]
  (* kg (total-reps sided shape)))

(>defn- ceil-div [a b]
  [nat-int? pos-int? => nat-int?]
  (quot (+ a b -1) b))

(>defn- index-of [coll x]
  [sequential? any? => [:maybe nat-int?]]
  (first (keep-indexed (fn [i y] (when (= x y) i)) coll)))

;; --- Calendar dates (pure; no host date types) ------------------------------
;; Day numbers count days since 1970-01-01 (Hinnant's civil-date algorithm), so
;; the same code runs on the JVM, bb and in the browser.

(def weekday-order [:mon :tue :wed :thu :fri :sat :sun])

(>defn date->day
  "Days since 1970-01-01 for a YYYY-MM-DD date (proleptic Gregorian)."
  [date]
  [::ms/date => int?]
  (let [[y m d] (map parse-long (str/split date #"-"))
        y   (if (<= m 2) (dec y) y)
        era (quot (if (neg? y) (- y 399) y) 400)
        yoe (- y (* era 400))
        doy (+ (quot (+ (* 153 (+ m (if (> m 2) -3 9))) 2) 5) (dec d))
        doe (+ (* yoe 365) (quot yoe 4) (- (quot yoe 100)) doy)]
    (+ (* era 146097) doe -719468)))

(>defn- pad2 [n]
  [nat-int? => :string]
  (if (< n 10) (str "0" n) (str n)))

(>defn day->date
  "YYYY-MM-DD for days since 1970-01-01."
  [day]
  [int? => ::ms/date]
  (let [z   (+ day 719468)
        era (quot (if (neg? z) (- z 146096) z) 146097)
        doe (- z (* era 146097))
        yoe (quot (- doe (quot doe 1460) (- (quot doe 36524)) (quot doe 146096)) 365)
        doy (- doe (- (+ (* 365 yoe) (quot yoe 4)) (quot yoe 100)))
        mp  (quot (+ (* 5 doy) 2) 153)
        d   (inc (- doy (quot (+ (* 153 mp) 2) 5)))
        m   (if (< mp 10) (+ mp 3) (- mp 9))
        y   (+ yoe (* era 400) (if (<= m 2) 1 0))]
    (str y "-" (pad2 m) "-" (pad2 d))))

(>defn weekday
  "Weekday keyword of a day number."
  [day]
  [int? => ::ms/weekday]
  (nth weekday-order (mod (+ day 3) 7)))

(>defn next-on
  "First day number on or after `day` that falls on weekday `wd`."
  [day wd]
  [int? ::ms/weekday => int?]
  (+ day (mod (- (index-of weekday-order wd) (index-of weekday-order (weekday day))) 7)))

(>defn next-training-day
  "First day number on or after `day` that falls on any of the cycle's
  weekdays: where the next session goes, whichever session it is."
  [cycle day]
  [::ms/cycle int? => int?]
  (apply min (map #(next-on day (:day/weekday %)) (:cycle/week cycle))))

(>defn backup-due
  "Whether Today should remind to back up: nil while nothing is logged (in
  this plan or an earlier one) or the last backup, on day `last`, is under
  v/backup-every-days old; :never when there's been no backup; otherwise
  the days since it."
  [athlete last today]
  [::ms/athlete [:maybe ::ms/backed-up] ::ms/date => ::ms/backup-due]
  (when (or (seq (:athlete/log athlete)) (some (comp seq :log) (:athlete/history athlete)))
    (if (nil? last)
      :never
      (let [days (- (date->day today) (date->day last))]
        (when (>= days v/backup-every-days) days)))))

;; --- Scheme -> ordered shapes ------------------------------------------------

(defmulti ^:private -shapes :scheme/type)

(>defn shapes
  "Every shape a scheme can produce, easiest first."
  [scheme]
  [::ms/scheme => ::ms/shapes]
  (-shapes scheme))

(defmethod -shapes :volume [{:scheme/keys [rungs max-sets]}]
  (mapv (fn [s] {:sets s :rungs rungs}) (range 1 (inc max-sets))))

(>defn- ladder [top]
  [pos-int? => ::ms/rungs]
  (vec (range top 0 -1)))

(defmethod -shapes :ladder [{:scheme/keys [start-top max-top max-ladders]}]
  (loop [top start-top, from 1, acc []]
    (if (> top max-top)
      acc
      (let [rungs (ladder top)
            steps (mapv (fn [n] {:sets n :rungs rungs})
                        (range from (inc max-ladders)))
            vol   (reps-per-side (peek steps))]
        ;; next rung starts at the ladder count that keeps volume
        (recur (inc top) (ceil-div vol (reduce + (ladder (inc top)))) (into acc steps))))))

(defmethod -shapes :density [{:scheme/keys [volume from-reps to-reps]}]
  (mapv (fn [r] {:sets (quot volume r) :rungs [r]})
        (range from-reps (inc to-reps))))

;; --- Track helpers -----------------------------------------------------------

(>defn track
  "Track `id` of `cycle`."
  [cycle id]
  [::ms/cycle :keyword => [:maybe ::ms/track]]
  (get-in cycle [:cycle/tracks id]))

(>defn sided
  "How the track's exercise counts sides."
  [exercises t]
  [::ms/exercises ::ms/track => ::ms/sided]
  (get-in exercises [(:track/exercise t) :exercise/sided]))

(>defn light-index
  "Light track position after `n-done` completed sessions. Holds at the end."
  [{:track/keys [scheme advance]} n-done]
  [::ms/track nat-int? => nat-int?]
  (let [all   (shapes scheme)
        start (index-of all (:advance/start advance))]
    (assert (some? start) "start shape not in scheme")
    (min (dec (count all)) (+ start (* (:advance/every advance) n-done)))))

(>defn heavy-fit
  "Largest shape index for heavy track `t` whose work is strictly below `cap`;
  0 when none fits."
  [t s cap]
  [::ms/track ::ms/sided number? => nat-int?]
  (let [kg (:track/kg t)]
    (or (last (keep-indexed (fn [i sh] (when (< (work-kg s kg sh) cap) i))
                            (shapes (:track/scheme t))))
        0)))

(>defn ->rx
  "A prescription for track `t` at `shape`."
  [t shape]
  [::ms/track ::ms/shape => ::ms/rx]
  {:rx/exercise (:track/exercise t)
   :rx/kg       (:track/kg t)
   :rx/sets     (:sets shape)
   :rx/rungs    (:rungs shape)
   :rx/timing   (:track/timing t)})

(>defn rx-shape
  "The shape part of a prescription."
  [rx]
  [::ms/rx => ::ms/shape]
  {:sets (:rx/sets rx) :rungs (:rx/rungs rx)})

;; --- Live state from the log -------------------------------------------------
;; Only :done advances a track; :partial (fewer sets than prescribed) repeats
;; the same shape.

(>defn- track-log [log id]
  [::ms/log :keyword => ::ms/log]
  (filterv #(= id (:log/track %)) log))

(>defn- n-done [log id]
  [::ms/log :keyword => nat-int?]
  (count (filter #(= :done (:log/outcome %)) (track-log log id))))

(declare current-session)

(>defn- light-this-week
  "Last log entry for track `id` in the week of the session in progress."
  [cycle log id]
  [::ms/cycle ::ms/log :keyword => [:maybe ::ms/log-entry]]
  (let [per-week (count (:cycle/week cycle))
        week     (quot (current-session cycle log) per-week)]
    (peek (filterv #(= week (quot (:log/session %) per-week)) (track-log log id)))))

(>defn current-shape
  "The shape track `id` should do next, given the log."
  [cycle exercises log id]
  [::ms/cycle ::ms/exercises ::ms/log :keyword => ::ms/shape]
  (let [t   (track cycle id)
        all (shapes (:track/scheme t))
        adv (:track/advance t)]
    (case (:advance/type adv)
      :walk  (nth all (light-index t (n-done log id)))
      :below (let [lid    (:advance/track adv)
                   light  (track cycle lid)
                   s      (sided exercises t)
                   ;; compare against this week's light session: the logged one
                   ;; if it already happened this week, else the upcoming one
                   cap    (work-kg s (:track/kg light)
                                   (or (some-> (light-this-week cycle log lid) :log/rx rx-shape)
                                       (current-shape cycle exercises log lid)))
                   fit    (heavy-fit t s cap)
                   last-e (peek (track-log log id))
                   last-i (some->> last-e :log/rx rx-shape (index-of all))]
               (nth all (cond (nil? last-i)                      fit
                              (not= :done (:log/outcome last-e)) last-i ; repeat
                              :else                              (max last-i fit)))))))

(>defn current-session
  "Session number in progress: the last logged one if it still has open slots,
  otherwise the next one."
  [cycle log]
  [::ms/cycle ::ms/log => nat-int?]
  (let [days (:cycle/week cycle)]
    (if-let [last-n (:log/session (peek log))]
      (let [day    (nth days (mod last-n (count days)))
            logged (set (map :log/track (filter #(= last-n (:log/session %)) log)))]
        (if (every? logged (:day/slots day)) (inc last-n) last-n))
      0)))

(>defn unlog
  "The log without track `id`'s entry in `session`; unchanged if there is none.
  Reopens that lift: the engine derives everything else from the log."
  [log session id]
  [::ms/log nat-int? :keyword => ::ms/log]
  (filterv #(not (and (= session (:log/session %)) (= id (:log/track %)))) log))

(>defn today
  "Everything the UI needs for the session in progress."
  [cycle exercises log]
  [::ms/cycle ::ms/exercises ::ms/log => ::ms/today]
  (let [days   (:cycle/week cycle)
        n      (current-session cycle log)
        day    (nth days (mod n (count days)))
        logged (into {} (comp (filter #(= n (:log/session %)))
                              (map (juxt :log/track identity)))
                     log)]
    {:session n
     :week    (inc (quot n (count days)))
     :day     day
     :slots   (vec (for [id (:day/slots day)
                         :let [t (track cycle id)]]
                     {:track t
                      :entry (logged id)
                      :rx    (or (:log/rx (logged id))
                                 (->rx t (current-shape cycle exercises log id)))}))}))

(>defn cycle-complete?
  "Every light track has a :done session at its last shape."
  [cycle log]
  [::ms/cycle ::ms/log => boolean?]
  (every? (fn [[id t]]
            (or (not= :light (:track/role t))
                (let [top (peek (shapes (:track/scheme t)))]
                  (boolean
                   (some #(and (= :done (:log/outcome %)) (= top (rx-shape (:log/rx %))))
                         (track-log log id))))))
          (:cycle/tracks cycle)))

;; --- Projection: the plan assuming every session is :done ---------------------

(>defn plan
  "Week-by-week plan, by simulating a log where everything is done."
  [cycle exercises]
  [::ms/cycle ::ms/exercises => ::ms/plan]
  (let [days (:cycle/week cycle)]
    (loop [log [], weeks [], guard 0]
      (if (or (cycle-complete? cycle log) (> guard 200))
        weeks
        (let [[log days*]
              (reduce (fn [[log acc] _]
                        (let [{:keys [session day slots]} (today cycle exercises log)]
                          [(into log (for [{:keys [track rx]} slots]
                                       {:log/date "" :log/session session
                                        :log/track (:track/id track)
                                        :log/rx rx :log/outcome :done}))
                           (conj acc {:day (:day/label day)
                                      :rx  (mapv :rx slots)})]))
                      [log []] days)]
          (recur log (conj weeks {:week (inc (count weeks)) :days days*}) (inc guard)))))))

;; --- Calendar: the cycle on real dates ---------------------------------------

(>defn- session-of
  "A schedule row for session `n` on `date`."
  [cycle n date slots]
  [::ms/cycle nat-int? ::ms/date [:vector ::ms/sched-slot] => ::ms/session]
  (let [days (:cycle/week cycle)
        day  (nth days (mod n (count days)))]
    {:session    n
     :week       (inc (quot n (count days)))
     :day        (:day/label day)
     :weekday    (:day/weekday day)
     :date       date
     :projected? (every? (comp nil? :outcome) slots)
     :slots      slots}))

(>defn- sched-slot
  "A schedule slot from a track id, its prescription and its log entry, if any."
  [id rx entry]
  [:keyword ::ms/rx [:maybe ::ms/log-entry] => ::ms/sched-slot]
  (cond-> {:track id :rx rx :outcome (:log/outcome entry)}
    (:log/sets entry)   (assoc :sets (:log/sets entry))
    (:log/note entry)   (assoc :note (:log/note entry))
    (:log/effort entry) (assoc :effort (:log/effort entry))
    (:log/actual entry) (assoc :actual (:log/actual entry))))

(>defn- mark-late
  "Mark each session done (or set) after the day it was due: the first
  training day after the previous session. Kept for logged sessions too, so
  missed days stay visible in history."
  [cycle rows]
  [::ms/cycle [:vector ::ms/session] => [:vector ::ms/session]]
  (into (if (seq rows) [(first rows)] [])
        (map (fn [prev row]
               (let [due (next-training-day cycle (inc (date->day (:date prev))))]
                 (cond-> row
                   (> (date->day (:date row)) due) (assoc :late-from (day->date due)))))
             rows (rest rows))))

(>defn schedule
  "Every session of the cycle on a date: logged ones as they happened, the
  rest projected in order onto the next training days (any of the cycle's
  weekdays) from `today-date` on, assuming each is logged Done. Partial
  sessions push the projection back.
  Missed days defer, never skip: a session whose day has passed moves to
  today, marked :late-from its original date, and later ones take the
  training days after it. An extra day moves them earlier the same way."
  [cycle exercises log today-date]
  [::ms/cycle ::ms/exercises ::ms/log ::ms/date => ::ms/schedule]
  (let [cur      (current-session cycle log)
        past     (for [[n es] (sort-by key (group-by :log/session log))
                       :when (< n cur)]
                   (session-of cycle n (:log/date (first es))
                               (mapv #(sched-slot (:log/track %) (:log/rx %) %) es)))
        last-day (some-> (peek log) :log/date date->day)
        now      (date->day today-date)
        start    (max now (if last-day (inc last-day) 0))]
    (loop [log log, from start, acc (vec past), guard 0]
      (if (or (cycle-complete? cycle log) (> guard 200))
        (mark-late cycle acc)
        (let [{:keys [session day slots]} (today cycle exercises log)
              logged (keep :entry slots)
              ;; only the session in progress can be overdue, and only once
              ;; training has started
              due    (when (and (zero? guard) (empty? logged) last-day)
                       (next-training-day cycle (inc last-day)))
              late?  (and due (< due now))
              date   (cond (seq logged) (:log/date (first logged))
                           late?        today-date
                           ;; a new plan starts on its first day's own weekday
                           (empty? log) (day->date (next-on from (:day/weekday day)))
                           :else        (day->date (next-training-day cycle from)))
              row    (session-of cycle session date
                                 (mapv (fn [{:keys [track rx entry]}]
                                         (sched-slot (:track/id track) rx entry))
                                       slots))]
          (recur (into log (for [{:keys [track rx entry]} slots :when (nil? entry)]
                             {:log/date date :log/session session
                              :log/track (:track/id track) :log/rx rx :log/outcome :done}))
                 (max from (inc (date->day date)))
                 (conj acc row)
                 (inc guard)))))))

(>defn progress
  "Headline numbers for a schedule: sessions fully logged, the week in
  progress, and the projected finish date."
  [sched]
  [::ms/schedule => ::ms/progress]
  (let [open? (fn [s] (some (comp nil? :outcome) (:slots s)))]
    {:done   (count (remove open? sched))
     :total  (count sched)
     :week   (or (:week (first (filter open? sched))) (:week (peek sched)) 1)
     :weeks  (or (:week (peek sched)) 0)
     :finish (:date (peek sched))}))

(>defn sets-done
  "Sets logged for an entry: the prescription's unless adjusted."
  [entry]
  [::ms/log-entry => nat-int?]
  (:log/sets entry (:rx/sets (:log/rx entry))))

(>defn adjust-sets
  "Adjust the sets done on track `id`'s entry in `session` by `delta`, never
  below 0. The count decides the outcome: the prescribed sets or more is
  Done (advances next time), fewer is Partial (repeats the step). Back at
  the prescription the adjustment is dropped."
  [log session id delta]
  [::ms/log nat-int? :keyword int? => ::ms/log]
  (mapv (fn [{:log/keys [rx] :as e}]
          (if (and (= session (:log/session e)) (= id (:log/track e)))
            (let [n      (max 0 (+ (sets-done e) delta))
                  target (:rx/sets rx)]
              (cond-> (assoc e :log/outcome (if (< n target) :partial :done))
                (= n target)    (dissoc :log/sets)
                (not= n target) (assoc :log/sets n)))
            e))
        log))

(def note-max "Longest note kept, in characters." 500)

(>defn set-note
  "Set the note on track `id`'s entry in `session`: trimmed and cut to
  `note-max`; a blank note removes it."
  [log session id text]
  [::ms/log nat-int? :keyword :string => ::ms/log]
  (let [t (str/trim text)
        t (subs t 0 (min note-max (count t)))]
    (mapv (fn [e]
            (if (and (= session (:log/session e)) (= id (:log/track e)))
              (if (str/blank? t) (dissoc e :log/note) (assoc e :log/note t))
              e))
          log)))

(>defn set-effort
  "Set how hard track `id`'s entry in `session` felt, 1 to 10; nil clears it."
  [log session id n]
  [::ms/log nat-int? :keyword [:maybe ::ms/effort] => ::ms/log]
  (mapv (fn [e]
          (if (and (= session (:log/session e)) (= id (:log/track e)))
            (if n (assoc e :log/effort n) (dissoc e :log/effort))
            e))
        log))

;; --- Plan vs actual: another variation or bell on the day ---------------------
;; The plan prescribes (:log/rx); the workout may differ (:log/actual).
;; Progression follows the prescription and the sets done; what was actually
;; lifted counts for work and shows next to the plan.

(>defn actual-rx
  "What a log entry's lift was actually done as: its prescription with any
  other variation or bell."
  [entry]
  [::ms/log-entry => ::ms/rx]
  (merge (:log/rx entry) (:log/actual entry)))

(>defn actual-diff
  "The parts of `actual` that differ from prescription `rx`; nil when none."
  [rx actual]
  [::ms/rx [:maybe ::ms/actual] => [:maybe ::ms/actual]]
  (not-empty (into {} (remove (fn [[k v]] (= v (get rx k))))
                   (select-keys actual [:rx/exercise :rx/kg]))))

(>defn set-actual
  "Record that track `id`'s entry in `session` was done with `actual` (a
  variation and/or bell), on top of any earlier change. Back at the
  prescription it's dropped; nil drops it too."
  [log session id actual]
  [::ms/log nat-int? :keyword [:maybe ::ms/actual] => ::ms/log]
  (mapv (fn [e]
          (if (and (= session (:log/session e)) (= id (:log/track e)))
            (if-let [d (and actual (actual-diff (:log/rx e) (merge (:log/actual e) actual)))]
              (assoc e :log/actual d)
              (dissoc e :log/actual))
            e))
        log))

(>defn swappable?
  "Can lift `a` be changed to `b` in a plan without starting over: the same
  main exercise, programmed the same way."
  [exercises a b]
  [::ms/exercises :keyword :keyword => :boolean]
  (let [ea (exercises a) eb (exercises b)]
    (boolean (and ea eb
                  (= (:exercise/family ea) (:exercise/family eb))
                  (= (:exercise/program ea) (:exercise/program eb))))))

;; --- Plan setup: lifts + bells + days <-> cycle --------------------------------

(>defn- track-id [ex role]
  [:keyword ::ms/role => :keyword]
  (keyword (str (name ex) "-" (name role))))

(>defn setup-lifts
  "Every lift of a setup, training day by training day."
  [setup]
  [::ms/draft => [:vector ::ms/lift]]
  (vec (mapcat :setup/lifts (:setup/groups setup))))

(>defn day-label
  "\"1A\" for training day 1's first turn, \"2B\" for day 2's second: the
  number is what the plan editor calls the training day."
  [g turn]
  [nat-int? nat-int? => :string]
  (str (inc g) (if (even? turn) "A" "B")))

(>defn role-in-turn
  "Lift `i`'s role on a training day's turn: the first turn (0) trains lift 1
  heavy, lift 2 light, lift 3 heavy; the second turn swaps them."
  [i turn]
  [nat-int? [:enum 0 1] => ::ms/role]
  (if (= (even? i) (zero? turn)) :heavy :light))

(>defn week-plan
  "A setup laid out Monday to Sunday: on each weekday, the training day done
  there, with every lift's role and bell. Rest days have no sessions. Takes
  a draft too, so the plan editor can show the week as it is edited; a third
  weekday on one training day turns like its first."
  [{:setup/keys [groups]}]
  [::ms/draft => [:vector ::ms/week-day]]
  (let [by-day (group-by first
                         (for [[g {:setup/keys [lifts days]}] (map-indexed vector groups)
                               [turn wd] (map-indexed vector days)]
                           [wd {:group g
                                :label (day-label g turn)
                                :lifts (vec (map-indexed
                                             (fn [i {:lift/keys [exercise light-kg heavy-kg]}]
                                               (let [role (role-in-turn i (mod turn 2))]
                                                 {:exercise exercise :role role
                                                  :kg (if (= :heavy role) heavy-kg light-kg)}))
                                             lifts))}]))]
    (mapv (fn [wd] {:weekday wd :sessions (mapv second (by-day wd))}) weekday-order)))

(>defn- lift-tracks
  "A lift's light track, walking its default programming, and its heavy track,
  kept below the light one."
  [exercises {:lift/keys [exercise light-kg heavy-kg]}]
  [::ms/exercises ::ms/lift => [:vector ::ms/track]]
  (let [p    (get-in exercises [exercise :exercise/program])
        lid  (track-id exercise :light)
        base {:track/exercise exercise
              :track/scheme   (:program/scheme p)
              :track/timing   (:program/timing p)}]
    [(assoc base :track/id lid :track/role :light :track/kg light-kg
            :track/advance {:advance/type  :walk
                            :advance/start (:program/start p)
                            :advance/every (:program/every p)})
     (assoc base :track/id (track-id exercise :heavy) :track/role :heavy :track/kg heavy-kg
            :track/advance {:advance/type :below :advance/track lid})]))

(>defn build-cycle
  "A cycle from a setup, using each lift's default programming. Each training
  day runs on its two weekdays: the first trains lift 1 heavy, lift 2 light,
  lift 3 heavy; the second the other way round. The week runs in weekday
  order from the first training day's first weekday."
  [exercises {:setup/keys [groups] :as setup}]
  [::ms/exercises ::ms/setup => ::ms/cycle]
  (let [lifts (setup-lifts setup)
        days  (for [[g {:setup/keys [lifts days]}] (map-indexed vector groups)
                    [turn wd] (map-indexed vector days)]
                {:day/label   (day-label g turn)
                 :day/weekday wd
                 :day/group   g
                 :day/turn    turn
                 :day/slots   (vec (map-indexed (fn [i {:lift/keys [exercise]}]
                                                  (track-id exercise (role-in-turn i turn)))
                                                lifts))})
        start (index-of weekday-order (:day/weekday (first days)))]
    {:cycle/id          (keyword "plan" (str/join "+" (map (comp name :lift/exercise) lifts)))
     :cycle/week        (vec (sort-by #(mod (- (index-of weekday-order (:day/weekday %)) start) 7) days))
     :cycle/tracks      (into {} (for [l lifts, t (lift-tracks exercises l)] [(:track/id t) t]))
     :cycle/on-complete [:heavier :complexity :density]}))

(>defn cycle-setup
  "The setup a cycle stands for: per training day, its lifts in first-turn
  order with their bells, and its two weekdays. A hand-written cycle without
  :day/group is one training day whose turns are its days in order."
  [cycle]
  [::ms/cycle => ::ms/setup]
  (let [tracks (vals (:cycle/tracks cycle))
        kg     (fn [ex role] (some #(when (and (= ex (:track/exercise %)) (= role (:track/role %)))
                                      (:track/kg %))
                                   tracks))
        groups (->> (map-indexed vector (:cycle/week cycle))
                    (group-by (fn [[_ d]] (:day/group d 0)))
                    (sort-by key)
                    (map (fn [[_ ds]] (map second (sort-by (fn [[i d]] (:day/turn d i)) ds)))))]
    {:setup/groups
     (vec (for [[a b] groups]
            {:setup/lifts (vec (for [ex (distinct (map #(:track/exercise (track cycle %)) (:day/slots a)))]
                                 {:lift/exercise ex
                                  :lift/light-kg (kg ex :light)
                                  :lift/heavy-kg (kg ex :heavy)}))
             :setup/days  [(:day/weekday a) (:day/weekday (or b a))]}))}))

(>defn assign-day
  "Put weekday `wd` on training day `g`, or make it a rest day when `g` is
  nil. A weekday holds one training day, so it leaves any other first; a
  training day left on no weekday stays, with its lifts, until it is
  removed. A training day's weekdays stay in week order once it gains one;
  a day that already holds `wd` is left alone, so its turns never flip
  unasked."
  [draft wd g]
  [::ms/draft ::ms/weekday [:maybe nat-int?] => ::ms/draft]
  (if (and g (some #{wd} (get-in draft [:setup/groups g :setup/days])))
    draft
    (let [cleared (update draft :setup/groups
                          (fn [gs] (mapv (fn [grp] (update grp :setup/days #(filterv (complement #{wd}) %))) gs)))]
      (if g
        (update-in cleared [:setup/groups g :setup/days]
                   #(vec (sort-by (partial index-of weekday-order) (conj % wd))))
        cleared))))

(def layouts
  "Weekday layouts the plan editor's shape picker offers, by number of
  training days: each training day's two weekdays."
  {1 [[[:mon :thu]] [[:tue :fri]] [[:wed :sat]]]
   2 [[[:mon :thu] [:tue :fri]] [[:mon :thu] [:wed :sat]] [[:mon :wed] [:tue :thu]]]
   3 [[[:mon :thu] [:tue :fri] [:wed :sat]] [[:mon :wed] [:tue :thu] [:fri :sun]]]})

(>defn reshape
  "The draft as `layout` (one weekday pair per training day) with
  `per-day` lifts on each. Each training day keeps its own lifts first, in
  order; empty slots take the lifts that no longer fit, then lifts from
  `spare`. Lifts beyond the slots are dropped."
  [draft layout per-day spare]
  [::ms/draft [:vector [:vector ::ms/weekday]] pos-int? [:sequential ::ms/lift] => ::ms/draft]
  (let [groups (:setup/groups draft)
        own    (mapv (fn [g] (vec (take per-day (get-in groups [g :setup/lifts])))) (range (count layout)))
        extra  (remove (set (apply concat own)) (setup-lifts draft))]
    {:setup/groups
     (first
      (reduce (fn [[out pool] [lifts days]]
                (let [k (- per-day (count lifts))]
                  [(conj out {:setup/lifts (into lifts (take k pool)) :setup/days days})
                   (drop k pool)]))
              [[] (concat extra spare)]
              (map vector own layout)))}))

(>defn save-kind
  "What saving `draft` over the plan set up as `current` does: nothing
  (:same); only moves training days to other weekdays (:days); changes
  lifts to other variations of the same exercise or other bells, in the
  same places, maybe with other weekdays (:lifts); both keep progress.
  Anything else starts a new plan (:new)."
  [exercises current draft]
  [::ms/exercises ::ms/setup ::ms/draft => ::ms/save-kind]
  (let [lifts (fn [s] (mapv :setup/lifts (:setup/groups s)))
        a     (lifts current)
        b     (lifts draft)]
    (cond (= current draft) :same
          (= a b)           :days
          (and (= (map count a) (map count b))
               (every? true? (map #(swappable? exercises (:lift/exercise %1) (:lift/exercise %2))
                                  (apply concat a) (apply concat b))))
          :lifts
          :else             :new)))

(>defn setup-errors
  "What's wrong with a draft, in words that say how to fix it in the plan
  editor's week; [] when it is a valid setup."
  [exercises {:setup/keys [groups]}]
  [::ms/exercises ::ms/draft => [:vector :string]]
  (let [ex-name (fn [id] (get-in exercises [id :exercise/name] (name id)))
        n       (count groups)
        lifts   (mapcat :setup/lifts groups)
        wd-name (into {} v/weekdays)]
    (vec (concat
          (when (zero? n) ["Add a training day."])
          (when (> n 3) ["Plan at most 3 training days, each done twice a week."])
          (for [[g {:setup/keys [lifts]}] (map-indexed vector groups)
                msg (concat
                     (when (empty? lifts) ["Pick at least one lift."])
                     (when (> (count lifts) 3) ["Pick at most 3 lifts, so a session stays under about 30 minutes."])
                     (for [{:lift/keys [exercise light-kg heavy-kg]} lifts
                           :when (<= heavy-kg light-kg)]
                       (str (ex-name exercise) ": the heavy bell (" heavy-kg " kg) must be heavier than the light bell ("
                            light-kg " kg).")))]
            (if (> n 1) (str "Day " (inc g) ": " msg) msg))
          (for [[id k] (frequencies (map :lift/exercise lifts)) :when (> k 1)]
            (str (ex-name id) " is in the plan twice. Pick a different lift for one of them."))
          (for [[g {:setup/keys [days]}] (map-indexed vector groups)
                :let [k (count (distinct days)) d (str "Day " (inc g))]
                :when (not= 2 k)]
            (case k
              0 (str d " has no weekdays. Tap two weekdays on its card.")
              1 (str d " is on one weekday. Tap a second weekday on its card.")
              (str d " is on " k " weekdays. Tap all but two to take them off.")))
          (for [[wd k] (frequencies (mapcat (comp distinct :setup/days) groups)) :when (> k 1)]
            (str (wd-name wd) " is picked for two training days. Pick another day for one of them."))))))

(>defn change-plan
  "Apply a new setup on `date`. Same training days with the same lifts and
  bells, only other weekdays: the current plan keeps going on the new
  weekdays, in its session order (:days). Anything else different: the
  current plan moves to history and a new one starts (:new); an unstarted
  plan is just replaced. Nothing different: :same."
  [exercises athlete setup date]
  [::ms/exercises ::ms/athlete ::ms/setup ::ms/date => ::ms/plan-change]
  (let [{:athlete/keys [cycle log]} athlete
        current  (cycle-setup cycle)
        weekdays (fn [a]
                   (update-in a [:athlete/cycle :cycle/week]
                              (fn [week]
                                (vec (map-indexed
                                      (fn [i d]
                                        (assoc d :day/weekday
                                               (get-in setup [:setup/groups (:day/group d 0)
                                                              :setup/days (:day/turn d (min i 1))])))
                                      week)))))]
    (case (save-kind exercises current setup)
      :same
      {:athlete athlete :kind :same}

      :days
      {:athlete (weekdays athlete) :kind :days}

      ;; same tracks (ids, progression, log), now on another variation or
      ;; bell; tracks are found before any change, so lifts may trade places
      :lifts
      {:athlete (let [tracks (vals (:cycle/tracks cycle))
                      moves  (for [[old new] (map vector (setup-lifts current) (setup-lifts setup))
                                   t tracks
                                   :when (= (:lift/exercise old) (:track/exercise t))]
                               [(:track/id t)
                                {:track/exercise (:lift/exercise new)
                                 :track/kg       (if (= :heavy (:track/role t)) (:lift/heavy-kg new) (:lift/light-kg new))}])]
                  (reduce (fn [a [id change]] (update-in a [:athlete/cycle :cycle/tracks id] merge change))
                          (weekdays athlete) moves))
       :kind    :lifts}

      :new
      {:athlete (cond-> (assoc athlete
                               :athlete/cycle (build-cycle exercises setup)
                               :athlete/log [])
                  (seq log) (update :athlete/history (fnil conj [])
                                    {:cycle cycle :log log :ended date :reason :changed}))
       :kind    :new})))

(>defn- plan-row [exercises cycle log ended reason current? today]
  [::ms/exercises ::ms/cycle ::ms/log [:maybe ::ms/date] [:maybe :keyword] :boolean ::ms/date
   => ::ms/plan-row]
  {:setup    (cycle-setup cycle)
   :started  (:log/date (first log))
   :ended    ended
   :current? current?
   :reason   reason
   :sessions (:done (progress (schedule cycle exercises log (or ended today))))})

(>defn plan-timeline
  "Every plan the athlete has had, newest first: the current one, then
  history. Older history entries may lack an end date."
  [exercises athlete today]
  [::ms/exercises ::ms/athlete ::ms/date => [:vector ::ms/plan-row]]
  (into [(plan-row exercises (:athlete/cycle athlete) (:athlete/log athlete) nil nil true today)]
        (for [{:keys [cycle log ended reason]} (rseq (vec (:athlete/history athlete)))]
          (plan-row exercises cycle log (or ended (:log/date (peek log))) reason false today))))

;; --- Forecast: plans after this one ------------------------------------------

(def bell-sizes
  "Kettlebell sizes sold in kg: 2 kg apart to 28, then 4 kg apart."
  [4 6 8 10 12 14 16 18 20 22 24 26 28 32 36 40 44 48])

(>defn step-up
  "The setup one bell size up: each lift's bells take the next size sold,
  whatever bells are owned. The heavy bell stops at the heaviest size and
  the light one stays below it, so a lift at the top repeats it."
  [setup]
  [::ms/setup => ::ms/setup]
  (let [up    (fn [kg] (or (first (filter #(> % kg) bell-sizes)) kg))
        below (fn [kg] (last (filter #(< % kg) bell-sizes)))
        lift  (fn [{:lift/keys [light-kg heavy-kg] :as l}]
                (let [heavy (max heavy-kg (up heavy-kg))
                      light (if-let [b (below heavy)] (max light-kg (min (up light-kg) b)) light-kg)]
                  (assoc l :lift/light-kg light :lift/heavy-kg heavy)))]
    (update setup :setup/groups (fn [gs] (mapv #(update % :setup/lifts (partial mapv lift)) gs)))))

(>defn chained-schedules
  "Plans assumed to follow `cycle`, each with the same lifts one bell size
  up (step-up) and its default programming (build-cycle), every session
  Done on its training days: the first from `from` on, each next one from
  the day after the one before finishes, while each one's first session
  is on or before `until`. At most 100 plans."
  [exercises cycle from until]
  [::ms/exercises ::ms/cycle ::ms/date ::ms/date => [:vector ::ms/schedule]]
  (let [end (date->day until)]
    (loop [setup (cycle-setup cycle), from from, acc [], guard 0]
      (if (or (> (date->day from) end) (>= guard 100))
        acc
        (let [setup (step-up setup)
              sched (schedule (build-cycle exercises setup) exercises [] from)]
          (if (or (empty? sched) (> (date->day (:date (first sched))) end))
            acc
            (recur setup (day->date (inc (date->day (:date (peek sched)))))
                   (conj acc sched) (inc guard))))))))

;; --- Work over time, across plans --------------------------------------------

(>defn week-start
  "Day number of the Monday on or before `day`."
  [day]
  [int? => int?]
  (- day (mod (+ day 3) 7)))

(>defn- rx-work
  "kg moved by `sets` sets of a prescription."
  [exercises rx sets]
  [::ms/exercises ::ms/rx nat-int? => nat-int?]
  (if (pos? sets)
    (long (work-kg (get-in exercises [(:rx/exercise rx) :exercise/sided]) (:rx/kg rx)
                   (assoc (rx-shape rx) :sets sets)))
    0))

(>defn- ladder-minutes
  "About how long one ladder with `top` as its top rung takes, in minutes."
  [top]
  [pos-int? => number?]
  (case top 1 0.5 2 0.75 3 1.25 4 1.75 5 2.5 (* top 0.5)))

(>defn rx-minutes
  "About how long `sets` sets of a prescription take, in minutes: a minute
  a set on the minute; with rest, each set's work (from the exercise's
  pace, or a ladder's length) plus the rest between sets."
  [exercises rx sets]
  [::ms/exercises ::ms/rx nat-int? => number?]
  (let [{:rx/keys [exercise rungs timing]} rx
        {:exercise/keys [rate-per-min sided]} (exercises exercise)]
    (if (zero? sets)
      0
      (case (:timing/type timing)
        :fixed-rest (let [work (cond (> (count rungs) 1) (ladder-minutes (first rungs))
                                     rate-per-min        (/ (total-reps sided {:sets 1 :rungs rungs}) rate-per-min)
                                     :else               0.5)
                          rest (/ (:timing/rest-s timing) 60)]
                      (- (* sets (+ work rest)) rest))
        (:emom :continuous) sets))))

(>defn- due-days
  "The day each schedule row counts toward on the plan line: the day it was
  due, the first day of its own weekday (Day 1A's Monday, say) after the
  session before it. A logged session counts on its day, or on the day it
  was due when done later. One not logged whose day has passed counts on
  that day, and the next one is due after it; one still ahead, on its
  projected day."
  [rows today-date]
  [[:sequential ::ms/session] ::ms/date => [:vector ::ms/date]]
  (let [now (date->day today-date)]
    (loop [rows rows, prev nil, acc []]
      (if-let [{:keys [date weekday slots]} (first rows)]
        (let [day  (date->day date)
              due  (when prev (next-on (inc prev) weekday))
              open (not-any? :outcome slots)]
          (cond
            (and due open (< due now)) (recur (rest rows) due (conj acc (day->date due)))
            (and due (> day due))      (recur (rest rows) day (conj acc (day->date due)))
            :else                      (recur (rest rows) day (conj acc date))))
        acc))))

(>defn- weekly
  "Per calendar week, Monday first, over every plan: :done sums `f` of
  what each logged lift was actually done as and its sets done; :planned
  sums it over the current plan's lifts not logged yet. Empty weeks in
  between are kept, so gaps show. :asked is what the plan asked for that
  week: every session as prescribed, on the day it was due, so a missed
  session's work stays under the line of the week it was planned for, and
  the week it moved to stands above its line. The weeks run on through
  the one holding `until`: :forecast sums `f` over the plans assumed to
  follow the current one (chained-schedules), from the day after its
  projected finish. `f` takes a prescription and sets."
  [f exercises athlete today until]
  [fn? ::ms/exercises ::ms/athlete ::ms/date ::ms/date => [:vector ::ms/work-week]]
  (let [add     (fn [m date v] (update m (week-start (date->day date)) (fnil + 0) v))
        logs    (concat (mapcat :log (:athlete/history athlete)) (:athlete/log athlete))
        done    (reduce (fn [m e] (add m (:log/date e) (f (actual-rx e) (sets-done e)))) {} logs)
        sched   (schedule (:athlete/cycle athlete) exercises (:athlete/log athlete) today)
        ;; every plan's sessions as schedule rows; earlier plans' from their logs
        plans   (conj (mapv (fn [{:keys [cycle log]}]
                              (for [[n es] (sort-by key (group-by :log/session log))]
                                (session-of cycle n (:log/date (first es))
                                            (mapv #(sched-slot (:log/track %) (:log/rx %) %) es))))
                            (:athlete/history athlete))
                      sched)
        asked   (reduce (fn [m rows]
                          (reduce (fn [m [{:keys [slots]} due]]
                                    (reduce (fn [m {:keys [rx]}] (add m due (f rx (:rx/sets rx)))) m slots))
                                  m (map vector rows (due-days rows today))))
                        {} plans)
        planned (reduce (fn [m {:keys [date slots]}]
                          (reduce (fn [m {:keys [rx outcome]}]
                                    (if outcome m (add m date (f rx (:rx/sets rx)))))
                                  m slots))
                        {} sched)
        horizon (week-start (date->day until))
        after   (max (date->day today) (inc (date->day (or (:date (peek sched)) today))))
        ahead   (reduce (fn [m {:keys [date slots]}]
                          (if (<= (week-start (date->day date)) horizon)
                            (reduce (fn [m {:keys [rx]}] (add m date (f rx (:rx/sets rx)))) m slots)
                            m))
                        {} (apply concat (chained-schedules exercises (:athlete/cycle athlete)
                                                            (day->date after) until)))
        ;; effort ratings of the lifts this measure counts (`f` > 0), so
        ;; Reps of one lift averages only that lift's ratings
        rated   (reduce (fn [m e]
                          (if (and (:log/effort e) (pos? (f (actual-rx e) (sets-done e))))
                            (update m (week-start (date->day (:log/date e))) (fnil conj []) (:log/effort e))
                            m))
                        {} logs)
        ks      (concat (keys done) (keys planned) (keys asked) (keys ahead))]
    (if (empty? ks)
      []
      (vec (for [d (range (apply min ks) (inc (max horizon (apply max ks))) 7)]
             (cond-> {:start   (day->date d) :done (Math/round (double (done d 0)))
                      :planned (Math/round (double (planned d 0)))
                      :asked   (Math/round (double (asked d 0)))}
               (ahead d) (assoc :forecast (Math/round (double (ahead d))))
               (rated d) (assoc :effort (let [es (rated d)]
                                          (/ (Math/round (* 10.0 (/ (reduce + es) (count es)))) 10.0)))))))))

(>defn effort-avg
  "The mean effort rating of the logged lifts that have one, to one
  decimal; nil when none do."
  [log]
  [::ms/log => [:maybe number?]]
  (let [es (keep :log/effort log)]
    (when (seq es) (/ (Math/round (* 10.0 (/ (reduce + es) (count es)))) 10.0))))

(>defn work-weeks
  "Work (kg moved) per calendar week over every plan, done and planned,
  then forecast through the week of `until` (see weekly)."
  [exercises athlete today until]
  [::ms/exercises ::ms/athlete ::ms/date ::ms/date => [:vector ::ms/work-week]]
  (weekly (partial rx-work exercises) exercises athlete today until))

(>defn plan-weeks
  "kg per week of the current plan, by plan week as Train counts them:
  :asked is what the week's sessions prescribe, :done what its logged lifts
  did (sets done, at the planned bell)."
  [exercises sched]
  [::ms/exercises ::ms/schedule => [:vector ::ms/week-work]]
  (let [kg (fn [rx sets] (rx-work exercises rx sets))]
    (->> (group-by :week sched)
         (sort-by key)
         (mapv (fn [[wk sessions]]
                 (let [slots (mapcat :slots sessions)]
                   {:week  wk
                    :asked (reduce + 0 (map (fn [{:keys [rx]}] (kg rx (:rx/sets rx))) slots))
                    :done  (reduce + 0 (map (fn [{:keys [rx outcome sets]}]
                                              (if outcome (kg rx (or sets (:rx/sets rx))) 0))
                                            slots))}))))))

(>defn rep-weeks
  "Reps per calendar week of one main exercise (`family`), whichever of its
  variations was done, over every plan: done, planned and forecast
  through the week of `until`. One-arm lifts
  count both sides."
  [exercises athlete today family until]
  [::ms/exercises ::ms/athlete ::ms/date :keyword ::ms/date => [:vector ::ms/work-week]]
  (weekly (fn [rx sets]
            (let [{f :exercise/family s :exercise/sided} (exercises (:rx/exercise rx))]
              (if (and (= family f) (pos? sets))
                (total-reps s (assoc (rx-shape rx) :sets sets))
                0)))
          exercises athlete today until))

(>defn minute-weeks
  "About how many minutes of lifting per calendar week, over every plan,
  done, planned and forecast: the same weeks as work-weeks."
  [exercises athlete today until]
  [::ms/exercises ::ms/athlete ::ms/date ::ms/date => [:vector ::ms/work-week]]
  (weekly (partial rx-minutes exercises) exercises athlete today until))

(>defn plan-vs-done
  "For each lift of the plan, in the order of its week: the sessions logged,
  how many were done with another variation or bell, the work they
  prescribed against the work actually done (kg moved, with the sets done),
  and the last session as planned and as done."
  [exercises cycle log]
  [::ms/exercises ::ms/cycle ::ms/log => [:vector ::ms/lift-diff]]
  (vec (for [id (distinct (mapcat :day/slots (:cycle/week cycle)))
             :let [es (track-log log id)]]
         {:track      id
          :sessions   (count es)
          :changed    (count (filter :log/actual es))
          :planned-kg (reduce + 0 (map #(rx-work exercises (:log/rx %) (:rx/sets (:log/rx %))) es))
          :done-kg    (reduce + 0 (map #(rx-work exercises (actual-rx %) (sets-done %)) es))
          :last       (some-> (peek es) actual-rx)
          :last-plan  (some-> (peek es) :log/rx)})))

(>defn plan-changes
  "When each plan after the first took over, oldest first, with its lifts'
  names: the day the plan before it ended."
  [exercises athlete today]
  [::ms/exercises ::ms/athlete ::ms/date => [:vector ::ms/plan-switch]]
  (let [rows (rseq (plan-timeline exercises athlete today))]
    (vec (for [[prev nxt] (partition 2 1 rows)
               :let [date (or (:ended prev) (:started nxt))]
               :when date]
           {:date  date
            :lifts (mapv #(get-in exercises [(:lift/exercise %) :exercise/name])
                         (setup-lifts (:setup nxt)))}))))

;; --- Bells you own -------------------------------------------------------------

(>defn starter-setup
  "A first plan from the welcome steps: one training day on two weekdays
  with `lifts` ([exercise-id ballistic?] each). Grinds start on your two
  lightest bells; ballistics, usually swung heavier, one bell up when you
  have three or more."
  [lifts days bells]
  [[:vector {:min 1 :max 3} [:tuple :keyword :boolean]] [:vector {:min 2} ::ms/weekday] [:vector {:min 2} ::ms/kg] => ::ms/setup]
  (let [b (vec (sort (distinct bells)))
        pair (fn [ballistic?] (if (and ballistic? (>= (count b) 3)) [(b 1) (b 2)] [(b 0) (b 1)]))]
    {:setup/groups
     [{:setup/lifts (mapv (fn [[ex ballistic?]]
                            (let [[l h] (pair ballistic?)]
                              {:lift/exercise ex :lift/light-kg l :lift/heavy-kg h}))
                          lifts)
       :setup/days  (vec (take 2 (sort-by (partial index-of weekday-order) (distinct days))))}]}))

;; --- Cycle completion --------------------------------------------------------

(>defn promote
  "Next cycle: heavy bell becomes light, next bell up becomes heavy.
  nil when there's no heavier bell (-> add complexity instead)."
  [cycle bells-kg]
  [::ms/cycle [:vector ::ms/kg] => [:maybe ::ms/cycle]]
  (let [tracks (:cycle/tracks cycle)
        moved  (reduce (fn [acc [id t]]
                         (if (= :heavy (:track/role t))
                           (let [light-id (get-in t [:track/advance :advance/track])
                                 next-kg  (first (filter #(> % (:track/kg t)) (sort bells-kg)))]
                             (if next-kg
                               (-> acc
                                   (assoc-in [light-id :track/kg] (:track/kg t))
                                   (assoc-in [id :track/kg] next-kg))
                               (reduced nil)))
                           acc))
                       tracks tracks)]
    (when moved (assoc cycle :cycle/tracks moved))))

;; --- Words -------------------------------------------------------------------

(>defn fmt-shape
  "`2 × 10` or `3 × (3-2-1)`."
  [{:keys [sets rungs]}]
  [::ms/shape => :string]
  (str sets " × " (if (= 1 (count rungs))
                    (first rungs)
                    (str "(" (str/join "-" rungs) ")"))))

(>defn fmt-rx
  "`16 kg  3 × (3-2-1)`."
  [rx]
  [::ms/rx => :string]
  (str (:rx/kg rx) " kg  " (fmt-shape (rx-shape rx))))

(>defn rx-cells
  "The card's four corners, always in this order: bell, pace (or rest),
  sets (or ladders), reps. Each is a label, a big value and optional unit
  and small print, so the same number is always in the same place."
  [sided {:rx/keys [kg sets rungs timing]}]
  [::ms/sided ::ms/rx => ::ms/cells]
  (let [ladder? (> (count rungs) 1)]
    [{:label "Bell" :value (str kg) :unit "kg"}
     (case (:timing/type timing)
       :emom       {:label "Pace" :value "Every min"}
       :fixed-rest {:label "Rest" :value (str (:timing/rest-s timing)) :unit "s"}
       :continuous {:label "Pace" :value "Nonstop"})
     {:label (if ladder? "Ladders" "Sets") :value (str sets)}
     (cond-> {:label "Reps" :value (str/join "-" rungs)}
       (= sided :alternating) (assoc :extra "per side"))]))

(>defn live-cells
  "While the timer runs, the pace and sets corners show the clock and the
  set in play instead, marked :live."
  [{:rx/keys [sets rungs]} mode {:keys [phase left] n :set}]
  [::ms/rx [:enum :emom :fixed-rest] ::ms/timer-phase => [:tuple ::ms/cell ::ms/cell]]
  (let [unit (if (and (= mode :fixed-rest) (> (count rungs) 1)) "Ladder" "Set")
        of   (str "of " sets)
        secs (fn [label] (cond-> {:label label :value (str left) :live true}
                           (= mode :fixed-rest) (assoc :unit "s")))]
    (case phase
      :lead-in  [(secs "Get ready") {:label unit :value "1" :unit of :live true}]
      :work     [(if (= mode :emom) (secs "Seconds left") {:label "Now" :value "Go" :live true})
                 {:label unit :value (str (inc n)) :unit of :live true}]
      :rest     [(assoc (secs "Rest") :unit "s") {:label (str "Next " (str/lower-case unit)) :value (str (inc n)) :unit of :live true}]
      :finished [{:label "Timer" :value "Done" :live true} {:label (str unit "s") :value (str sets) :live true}])))

(>defn- plural [n word]
  [nat-int? :string => :string]
  (str n " " word (when (not= 1 n) "s")))

(>defn describe
  "The prescription in plain words, so nobody has to decode the notation."
  [sided {:rx/keys [sets rungs timing]}]
  [::ms/sided ::ms/rx => :string]
  (let [ladder? (> (count rungs) 1)
        side    (if (= sided :alternating) " per side" "")
        what    (if ladder?
                  (str (plural sets "ladder") " of " (str/join "-" rungs) ": "
                       (str/join ", " (for [r rungs]
                                        (if (= sided :alternating)
                                          (str r " left, " r " right")
                                          (plural r "rep"))))
                       ", without putting the bell down.")
                  (str (plural sets "set") " of " (first rungs) side "."))
        how     (case (:timing/type timing)
                  :emom       " Start a set at the top of each minute; rest for whatever is left of it."
                  :fixed-rest (str " Rest " (:timing/rest-s timing) " s after each "
                                   (if ladder? "ladder" "set") ".")
                  :continuous " Keep moving, no rest.")]
    (str what how)))

(>defn next-step
  "What a just-logged entry means for the next time this track comes up.
  A heavy track's next step depends on a light session that hasn't happened
  yet, so it reports :follows-light instead of guessing."
  [cycle exercises log-after id]
  [::ms/cycle ::ms/exercises ::ms/log :keyword => ::ms/next-step]
  (let [t       (track cycle id)
        next-rx (->rx t (current-shape cycle exercises log-after id))
        entry   (peek (track-log log-after id))
        same?   (= (rx-shape next-rx) (rx-shape (:log/rx entry)))]
    {:rx   next-rx
     :kind (cond (not= :done (:log/outcome entry)) :repeat
                 (= :heavy (:track/role t))         :follows-light
                 same?                              :hold
                 :else                              :advance)}))

;; --- Which plan a week belongs to --------------------------------------------

(>defn plan-for-week
  "Which plan the calendar week starting `monday` belongs to, as an index
  into `rows`, plans newest first as plan-timeline gives them. The current
  plan owns this week and every later one, and earlier weeks from its first
  logged lift on, or from the day it replaced the plan before it while
  nothing is logged. An earlier plan owns the weeks from its own first
  logged lift up to the next plan's; the oldest plan, anything before."
  [rows this-monday monday]
  [[:vector [:map [:started [:maybe ::ms/date]] [:ended [:maybe ::ms/date]]]] ::ms/date ::ms/date
   => nat-int?]
  (let [sunday (day->date (+ 6 (date->day monday)))
        from   (fn [i {:keys [started ended]}]
                 (if (zero? i) (or started (:ended (get rows 1))) (or started ended)))]
    (if (or (<= (count rows) 1) (not (neg? (compare monday this-monday))))
      0
      (or (first (keep-indexed (fn [i row]
                                 (let [f (from i row)]
                                   (when (and f (not (pos? (compare f sunday)))) i)))
                               rows))
          (dec (count rows))))))
