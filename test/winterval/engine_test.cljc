(ns winterval.engine-test
  (:require [fulcro-spec.core :refer [specification behavior component assertions =>]]
            [winterval.engine :as sut]
            [winterval.malli-specs]
            [winterval.model :as model]))

;; --- Fixtures ----------------------------------------------------------------

(def cyc model/swing+cp-cycle)
(def ex model/exercises)
(def swing-light (get-in cyc [:cycle/tracks :swing-light]))
(def swing-heavy (get-in cyc [:cycle/tracks :swing-heavy]))
(def cp-light (get-in cyc [:cycle/tracks :cp-light]))

(def volume {:scheme/type :volume :scheme/rungs [10] :scheme/max-sets 3})
(def ladder {:scheme/type :ladder :scheme/start-top 3 :scheme/max-top 5 :scheme/max-ladders 5})
(def density {:scheme/type :density :scheme/volume 100 :scheme/from-reps 5 :scheme/to-reps 10})

(defn rx [kg sets rungs timing]
  {:rx/exercise :kb/swing :rx/kg kg :rx/sets sets :rx/rungs rungs :rx/timing timing})

(defn entry
  "A log entry; a :partial one logs one set fewer than prescribed, as the
  app does when Sets done is lowered."
  [session track r outcome]
  (cond-> {:log/date "2026-11-16" :log/session session :log/track track :log/rx r :log/outcome outcome}
    (= :partial outcome) (assoc :log/sets (dec (:rx/sets r)))))

(defn log-session
  "Log every open slot of the session in progress; outcome per track, default :done."
  [log outcomes]
  (let [{:keys [session slots]} (sut/today cyc ex log)]
    (into log (for [{:keys [track rx]} slots]
                (entry session (:track/id track) rx (get outcomes (:track/id track) :done))))))

(defn fmt-week [{:keys [days]}] (mapv #(mapv sut/fmt-rx (:rx %)) days))

;; --- Arithmetic --------------------------------------------------------------

(specification {:covers {`winterval.engine/reps-per-side "50738f"}} "reps-per-side"
  (assertions
    "multiplies sets by reps per set"
    (sut/reps-per-side {:sets 4 :rungs [10]}) => 40
    "sums the rungs of a ladder"
    (sut/reps-per-side {:sets 3 :rungs [3 2 1]}) => 18))

(specification {:covers {`winterval.engine/total-reps "44fbb4,ba7526"}} "total-reps"
  (assertions
    "counts bilateral reps once"
    (sut/total-reps :bilateral {:sets 2 :rungs [10]}) => 20
    "counts alternating reps for both sides"
    (sut/total-reps :alternating {:sets 2 :rungs [10]}) => 40))

(specification {:covers {`winterval.engine/work-kg "5d1202,d2077f"}} "work-kg"
  (assertions
    "multiplies bell weight by total reps"
    (sut/work-kg :alternating 16 {:sets 3 :rungs [3 2 1]}) => 576))

;; --- Schemes -----------------------------------------------------------------

(specification {:covers {`winterval.engine/shapes "b9407e,966743" `winterval.engine/-shapes "4580e9" `winterval.engine/ceil-div "a06361" `winterval.engine/ladder "3b0042"}} "shapes"
  (component "volume scheme"
    (assertions
      "adds one set per step at fixed rungs, from 1 to max-sets"
      (sut/shapes volume) => [{:sets 1 :rungs [10]} {:sets 2 :rungs [10]} {:sets 3 :rungs [10]}]))
  (component "ladder scheme"
    (let [s (sut/shapes ladder)]
      (assertions
        "starts with 1 ladder at the start top"
        (first s) => {:sets 1 :rungs [3 2 1]}
        "adds ladders up to max-ladders before adding a rung"
        (nth s 4) => {:sets 5 :rungs [3 2 1]}
        "after a new rung, starts at the ladder count that keeps volume (30 / 10 = 3)"
        (nth s 5) => {:sets 3 :rungs [4 3 2 1]}
        "rounds that ladder count up (50 / 15 -> 4)"
        (nth s 8) => {:sets 4 :rungs [5 4 3 2 1]}
        "stops at max-top with max-ladders"
        (last s) => {:sets 5 :rungs [5 4 3 2 1]})))
  (component "density scheme"
    (assertions
      "adds a rep per set and cuts sets to floor(volume / reps)"
      (map (juxt :sets (comp first :rungs)) (sut/shapes density))
      => [[20 5] [16 6] [14 7] [12 8] [11 9] [10 10]])))

;; --- Track helpers -----------------------------------------------------------

(specification {:covers {`winterval.engine/track "6f585b"}} "track"
  (assertions
    "returns the track with that id"
    (:track/kg (sut/track cyc :cp-light)) => 16
    "returns nil for an unknown id"
    (sut/track cyc :nope) => nil))

(specification {:covers {`winterval.engine/sided "3e1ed4"}} "sided"
  (assertions
    "reads sidedness from the track's exercise"
    (sut/sided ex swing-light) => :bilateral
    (sut/sided ex cp-light) => :alternating))

(specification {:covers {`winterval.engine/light-index "096598,675df0" `winterval.engine/index-of "978b9a"}} "light-index"
  (assertions
    "starts at the start shape (4 sets is index 3)"
    (sut/light-index swing-light 0) => 3
    "moves `every` steps per completed session"
    (sut/light-index swing-light 2) => 7
    "holds at the last shape"
    (sut/light-index swing-light 10) => 9))

(specification {:covers {`winterval.engine/heavy-fit "140268,3ea4ab"}} "heavy-fit"
  (assertions
    "picks the largest shape whose work is below the cap (24 kg x 20 = 480 < 640)"
    (sut/heavy-fit swing-heavy :bilateral 640) => 1
    "excludes a shape whose work equals the cap (24 x 30 = 720)"
    (sut/heavy-fit swing-heavy :bilateral 720) => 1
    "falls back to the first shape when nothing fits"
    (sut/heavy-fit swing-heavy :bilateral 100) => 0))

(specification {:covers {`winterval.engine/->rx "724cfb"}} "->rx"
  (let [r (sut/->rx cp-light {:sets 3 :rungs [3 2 1]})]
    (assertions
      "takes exercise, bell and timing from the track"
      ((juxt :rx/exercise :rx/kg :rx/timing) r) => [:kb/clean-press 16 model/rest-60]
      "takes sets and rungs from the shape"
      ((juxt :rx/sets :rx/rungs) r) => [3 [3 2 1]])))

(specification {:covers {`winterval.engine/rx-shape "a177ba"}} "rx-shape"
  (assertions
    "keeps only sets and rungs"
    (sut/rx-shape (rx 16 4 [10] model/emom)) => {:sets 4 :rungs [10]}))

;; --- Live state --------------------------------------------------------------

(specification {:covers {`winterval.engine/current-shape "ea39f2,294d7b" `winterval.engine/track-log "cc70ae" `winterval.engine/n-done "a08b15,7637fe" `winterval.engine/light-this-week "f469ef,e2cd1c"}} "current-shape"
  (component "light (walking) track"
    (assertions
      "starts at its start shape"
      (sut/current-shape cyc ex [] :swing-light) => {:sets 4 :rungs [10]}
      "advances after a done session"
      (sut/current-shape cyc ex (-> [] (log-session {}) (log-session {})) :swing-light)
      => {:sets 6 :rungs [10]}
      "repeats after a partial session"
      (sut/current-shape cyc ex (-> [] (log-session {}) (log-session {:swing-light :partial}))
                         :swing-light)
      => {:sets 4 :rungs [10]}))
  (component "heavy (derived) track"
    (assertions
      "stays below this week's upcoming light session (light 16 x 40 = 640)"
      (sut/current-shape cyc ex [] :swing-heavy) => {:sets 2 :rungs [10]}
      "uses the light session already logged this week, not next week's"
      (sut/current-shape cyc ex (log-session [] {}) :cp-heavy) => {:sets 1 :rungs [3 2 1]}
      "repeats its last shape after a partial session"
      (let [log (-> [] (log-session {:swing-heavy :partial}) (log-session {}))]
        (sut/current-shape cyc ex log :swing-heavy))
      => {:sets 2 :rungs [10]}
      "never goes below its last done shape"
      (let [big  (rx 24 5 [10] model/emom)
            log  [(entry 0 :swing-heavy big :done)]]
        (sut/current-shape cyc ex log :swing-heavy))
      => {:sets 5 :rungs [10]})))

(specification {:covers {`winterval.engine/current-session "eb5fe3"}} "current-session"
  (let [first-slot (-> (sut/today cyc ex []) :slots first)]
    (assertions
      "is 0 with an empty log"
      (sut/current-session cyc []) => 0
      "stays on a session that still has open slots"
      (sut/current-session cyc [(entry 0 :swing-heavy (:rx first-slot) :done)]) => 0
      "moves on once every slot of the session is logged"
      (sut/current-session cyc (log-session [] {})) => 1)))

(specification {:covers {`winterval.engine/unlog "fde26a"}} "unlog"
  (let [log  (log-session [] {})
        swing (first log)]
    (assertions
      "removes the track's entry in that session"
      (mapv :log/track (sut/unlog log 0 :swing-heavy)) => [:cp-light]
      "keeps entries of the same track in other sessions"
      (count (sut/unlog (conj log (assoc swing :log/session 2)) 0 :swing-heavy)) => 2
      "returns the log unchanged when there is no such entry"
      (sut/unlog log 1 :swing-heavy) => log
      "reopens the session, so today returns to it with that slot open"
      (let [t (sut/today cyc ex (sut/unlog log 0 :swing-heavy))]
        [(:session t) (:entry (first (:slots t)))]) => [0 nil])))

(specification {:covers {`winterval.engine/today "d29882,d4ff9b"}} "today"
  (let [t0 (sut/today cyc ex [])
        t1 (sut/today cyc ex (log-session [] {}))
        t2 (sut/today cyc ex (log-session (log-session [] {}) {}))
        ;; day B half done: light swing logged Done at 4 x 10, which moves the
        ;; track's current prescription on to 6 x 10
        half (let [log (log-session [] {})
                   s   (first (:slots (sut/today cyc ex log)))]
               (sut/today cyc ex (conj log (entry 1 :swing-light (:rx s) :done))))]
    (assertions
      "starts on week 1, day A"
      ((juxt :session :week (comp :day/label :day)) t0) => [0 1 "A"]
      "has one slot per track of the day, in order"
      (mapv (comp :track/id :track) (:slots t0)) => [:swing-heavy :cp-light]
      "unlogged slots have no entry and the current prescription"
      ((juxt :entry (comp sut/fmt-rx :rx)) (first (:slots t0))) => [nil "24 kg  2 × 10"]
      "a logged slot shows its entry and the prescription it was logged with"
      ((juxt (comp :log/outcome :entry) (comp sut/fmt-rx :rx)) (first (:slots half)))
      => [:done "16 kg  4 × 10"]
      "rotates to the next day"
      (get-in t1 [:day :day/label]) => "B"
      "counts weeks from the day rotation"
      (:week t2) => 2)))

(specification {:covers {`winterval.engine/cycle-complete? "1880fe,723e7a"}} "cycle-complete?"
  (let [top-cp    (rx 16 5 [5 4 3 2 1] model/rest-60)
        top-swing (rx 16 10 [10] model/emom)]
    (assertions
      "is false with no sessions"
      (sut/cycle-complete? cyc []) => false
      "is false until every light track is done at its top shape"
      (sut/cycle-complete? cyc [(entry 0 :swing-light top-swing :done)]) => false
      "is true when every light track is done at its top shape"
      (sut/cycle-complete? cyc [(entry 0 :swing-light top-swing :done)
                                (entry 1 :cp-light top-cp :done)]) => true
      "doesn't count a partial session at the top"
      (sut/cycle-complete? cyc [(entry 0 :swing-light top-swing :done)
                                (entry 1 :cp-light top-cp :partial)]) => false)))

(specification {:covers {`winterval.engine/plan "52fbe8,0b899f"}} "plan"
  (let [p (sut/plan cyc ex)]
    (assertions
      "runs until the light tracks top out (8 weeks for 16/24)"
      (count p) => 8
      "numbers weeks from 1"
      (mapv :week p) => [1 2 3 4 5 6 7 8]
      "week 1 starts every track at its start"
      (fmt-week (first p)) => [["24 kg  2 × 10" "16 kg  3 × (3-2-1)"]
                               ["16 kg  4 × 10" "24 kg  1 × (3-2-1)"]]
      "week 8 ends with light C&P at the top and swings holding at 10 x 10"
      (fmt-week (last p)) => [["24 kg  6 × 10" "16 kg  5 × (5-4-3-2-1)"]
                              ["16 kg  10 × 10" "24 kg  4 × (4-3-2-1)"]])))

;; --- Bells you own -------------------------------------------------------------

(specification {:covers {`winterval.engine/starter-setup "5b8f74,281a30"}} "starter-setup"
  (let [s  (sut/starter-setup [[:kb/swing true] [:kb/press false]] [:fri :mon] [20 12 16])
        [swing press] (get-in s [:setup/groups 0 :setup/lifts])]
    (assertions
      "makes one training day"
      (count (:setup/groups s)) => 1
      "puts the two weekdays in week order"
      (get-in s [:setup/groups 0 :setup/days]) => [:mon :fri]
      "keeps the lifts in the order picked"
      (mapv :lift/exercise [swing press]) => [:kb/swing :kb/press]
      "starts a grind on the two lightest bells"
      ((juxt :lift/light-kg :lift/heavy-kg) press) => [12 16]
      "starts a ballistic one bell up when there are three or more"
      ((juxt :lift/light-kg :lift/heavy-kg) swing) => [16 20]
      "starts a ballistic on the two lightest when there are only two"
      (get-in (sut/starter-setup [[:kb/swing true]] [:tue :sat] [16 24]) [:setup/groups 0 :setup/lifts 0 :lift/light-kg]) => 16)))

;; --- Cycle completion --------------------------------------------------------

(specification {:covers {`winterval.engine/promote "4428f4"}} "promote"
  (let [p (sut/promote cyc [16 24 32 40])]
    (assertions
      "moves each heavy bell to its light track"
      (get-in p [:cycle/tracks :swing-light :track/kg]) => 24
      "gives the heavy track the next bell up, not the heaviest"
      (get-in p [:cycle/tracks :swing-heavy :track/kg]) => 32
      "returns nil when a heavy track has no heavier bell"
      (sut/promote cyc [16 24]) => nil)))

;; --- Words -------------------------------------------------------------------

(specification {:covers {`winterval.engine/fmt-shape "d56ec7"}} "fmt-shape"
  (assertions
    "writes single-rung sets plainly"
    (sut/fmt-shape {:sets 2 :rungs [10]}) => "2 × 10"
    "writes ladders in parentheses"
    (sut/fmt-shape {:sets 3 :rungs [3 2 1]}) => "3 × (3-2-1)"))

(specification {:covers {`winterval.engine/fmt-rx "087114,6257f7"}} "fmt-rx"
  (assertions
    "puts the bell weight before the shape"
    (sut/fmt-rx (rx 16 2 [10] model/emom)) => "16 kg  2 × 10"))

(specification {:covers {`winterval.engine/describe "c5fc2d,2e35b7" `winterval.engine/plural "88e574"}} "describe"
  (assertions
    "explains EMOM sets"
    (sut/describe :bilateral (rx 16 2 [10] model/emom))
    => "2 sets of 10. Start a set at the top of each minute; rest for whatever is left of it."
    "spells out every rung of a ladder, left then right"
    (sut/describe :alternating (rx 16 3 [3 2 1] model/rest-60))
    => (str "3 ladders of 3-2-1: 3 left, 3 right, 2 left, 2 right, 1 left, 1 right, "
            "without putting the bell down. Rest 60 s after each ladder.")
    "counts plain reps on each rung of a two-handed ladder"
    (sut/describe :bilateral (rx 20 2 [3 2 1] model/rest-60))
    => (str "2 ladders of 3-2-1: 3 reps, 2 reps, 1 rep, "
            "without putting the bell down. Rest 60 s after each ladder.")
    "says 'per side' and 'set' for alternating single-rung work"
    (sut/describe :alternating (rx 16 4 [5] model/rest-60))
    => "4 sets of 5 per side. Rest 60 s after each set."
    "uses the singular for one set"
    (sut/describe :bilateral (rx 16 1 [10] {:timing/type :continuous}))
    => "1 set of 10. Keep moving, no rest."))

(specification {:covers {`winterval.engine/rx-cells "f12b06,383511"}} "rx-cells"
  (let [swing (sut/rx-cells :bilateral (rx 24 4 [10] model/emom))
        cp    (sut/rx-cells :alternating (rx 16 3 [3 2 1] model/rest-60))]
    (assertions
      "bell first, in kg"
      (first swing) => {:label "Bell" :value "24" :unit "kg"}
      "EMOM work reads as a pace"
      (second swing) => {:label "Pace" :value "Every min"}
      "rest work shows the rest instead, in seconds"
      (second cp) => {:label "Rest" :value "60" :unit "s"}
      "continuous work reads as nonstop"
      (:value (second (sut/rx-cells :bilateral (rx 16 1 [10] {:timing/type :continuous})))) => "Nonstop"
      "counts sets, or ladders when there are rungs"
      [(nth swing 2) (nth cp 2)] => [{:label "Sets" :value "4"} {:label "Ladders" :value "3"}]
      "reps are the rungs; per side for one-arm lifts"
      [(nth swing 3) (nth cp 3)] => [{:label "Reps" :value "10"} {:label "Reps" :value "3-2-1" :extra "per side"}])))

(specification {:covers {`winterval.engine/live-cells "8bf482"}} "live-cells"
  (let [swing (rx 24 4 [10] model/emom)
        cp    (rx 16 3 [3 2 1] model/rest-60)]
    (assertions
      "counts down the lead-in to the first set"
      (sut/live-cells swing :emom {:phase :lead-in :set 0 :left 4})
      => [{:label "Get ready" :value "4" :live true} {:label "Set" :value "1" :unit "of 4" :live true}]
      "EMOM work shows the seconds left in the minute and the set in play"
      (sut/live-cells swing :emom {:phase :work :set 1 :left 37})
      => [{:label "Seconds left" :value "37" :live true} {:label "Set" :value "2" :unit "of 4" :live true}]
      "work with rest has no clock: go"
      (first (sut/live-cells cp :fixed-rest {:phase :work :set 0 :left nil})) => {:label "Now" :value "Go" :live true}
      "rest counts down in seconds, with the next ladder"
      (sut/live-cells cp :fixed-rest {:phase :rest :set 1 :left 45})
      => [{:label "Rest" :value "45" :unit "s" :live true} {:label "Next ladder" :value "2" :unit "of 3" :live true}]
      "finished shows done and the total"
      (sut/live-cells swing :emom {:phase :finished :set 4 :left nil})
      => [{:label "Timer" :value "Done" :live true} {:label "Sets" :value "4" :live true}])))

(specification {:covers {`winterval.engine/next-step "fa5fcf,d4ff9b"}} "next-step"
  (let [failed (log-session [] {:cp-light :partial})
        done2  (-> [] (log-session {}) (log-session {}))
        ;; four done light swing sessions: 4, 6, 8, 10 sets -> at the top
        top    (vec (map-indexed (fn [i sets] (entry (inc (* 2 i)) :swing-light
                                                     (rx 16 sets [10] model/emom) :done))
                                 [4 6 8 10]))]
    (assertions
      "reports :repeat with the same prescription after a non-done session"
      ((juxt :kind (comp sut/fmt-rx :rx)) (sut/next-step cyc ex failed :cp-light))
      => [:repeat "16 kg  3 × (3-2-1)"]
      "reports :follows-light for a done heavy session"
      (:kind (sut/next-step cyc ex failed :swing-heavy)) => :follows-light
      "reports :advance with the next prescription for a light track that moved"
      ((juxt :kind (comp sut/fmt-rx :rx)) (sut/next-step cyc ex done2 :swing-light))
      => [:advance "16 kg  6 × 10"]
      "reports :hold for a light track already at its top"
      (:kind (sut/next-step cyc ex top :swing-light)) => :hold)))

;; --- Calendar dates ----------------------------------------------------------

(specification {:covers {`winterval.engine/date->day "e18595"}} "date->day"
  (assertions
    "counts days from 1970-01-01"
    (sut/date->day "1970-01-01") => 0
    (sut/date->day "2026-11-12") => 20769
    "includes Feb 29 in leap years"
    (- (sut/date->day "2024-03-01") (sut/date->day "2024-02-28")) => 2
    "skips Feb 29 in common years"
    (- (sut/date->day "2026-03-01") (sut/date->day "2026-02-28")) => 1
    "crosses year ends"
    (- (sut/date->day "2027-01-01") (sut/date->day "2026-12-31")) => 1))

(specification {:covers {`winterval.engine/day->date "eb656c,abdd3d"
                         `winterval.engine/pad2      "41894d"}} "day->date"
  (assertions
    "formats day 0 as 1970-01-01"
    (sut/day->date 0) => "1970-01-01"
    "zero-pads month and day"
    (sut/day->date (sut/date->day "2027-01-04")) => "2027-01-04"
    "returns Feb 29 in a leap year"
    (sut/day->date (inc (sut/date->day "2024-02-28"))) => "2024-02-29"
    "round-trips every week from 1970 to 2189"
    (every? #(= % (sut/date->day (sut/day->date %))) (range 0 80000 7)) => true))

(specification {:covers {`winterval.engine/weekday "b6fda9,b8506f"}} "weekday"
  (assertions
    "1970-01-01 was a Thursday"
    (sut/weekday 0) => :thu
    "2026-11-16 is a Monday"
    (sut/weekday (sut/date->day "2026-11-16")) => :mon
    "repeats every 7 days"
    (sut/weekday (+ 7 (sut/date->day "2026-11-16"))) => :mon))

(specification {:covers {`winterval.engine/next-on "6693db,16ef72"}} "next-on"
  (let [thu (sut/date->day "2026-11-12")]
    (assertions
      "is the same day when it already falls on the weekday"
      (sut/next-on thu :thu) => thu
      "moves forward within the week"
      (sut/day->date (sut/next-on thu :sat)) => "2026-11-14"
      "wraps into next week"
      (sut/day->date (sut/next-on thu :mon)) => "2026-11-16")))

;; --- Calendar: the cycle on real dates ---------------------------------------

(defn- rows [sched] (mapv (juxt :date :projected? #(mapv :outcome (:slots %))) sched))

(specification {:covers {`winterval.engine/schedule   "3117c6,ac6067"
                         `winterval.engine/session-of "e477a6"}} "schedule"
  (behavior "with nothing logged"
    (let [s (sut/schedule cyc ex [] "2026-11-12")]
      (assertions
        "puts the first session on its next weekday from today"
        (mapv (juxt :session :day :date) (take 2 s)) => [[0 "A" "2026-11-16"] [1 "B" "2026-11-19"]]
        "numbers the weeks from 1"
        (mapv :week (take 3 s)) => [1 1 2]
        "marks every session projected"
        (every? :projected? s) => true
        "ends at the session that completes the cycle"
        [(count s) (:date (peek s))] => [15 "2027-01-04"]
        "starts from today when the weekday has already passed"
        (:date (first (sut/schedule cyc ex [] "2026-11-17"))) => "2026-11-23")))
  (behavior "with sessions logged"
    (assertions
      "keeps logged sessions on their logged date with their outcomes"
      (rows (take 2 (sut/schedule cyc ex (log-session [] {}) "2026-11-16")))
      => [["2026-11-16" false [:done :done]] ["2026-11-19" true [nil nil]]]
      "dates a half-logged session by its entry and leaves the open slot empty"
      (first (rows (sut/schedule cyc ex [(first (log-session [] {}))] "2026-11-18")))
      => ["2026-11-16" false [:done nil]]
      "projects after the last logged date, not before it"
      (:date (second (sut/schedule cyc ex (log-session [] {}) "2026-11-10"))) => "2026-11-19"
      "adds sessions when a lift falls short"
      (> (count (sut/schedule cyc ex (log-session [] {:cp-light :partial}) "2026-11-16")) 15) => true)))

(specification {:covers {`winterval.engine/progress "8600ae"}} "progress"
  (let [l0 (log-session [] {})]
    (assertions
      "counts fully logged sessions"
      (:done (sut/progress (sut/schedule cyc ex l0 "2026-11-16"))) => 1
      "does not count a half-logged session"
      (:done (sut/progress (sut/schedule cyc ex [(first l0)] "2026-11-16"))) => 0
      "the week in progress is the first week with an open slot"
      (:week (sut/progress (sut/schedule cyc ex (log-session l0 {}) "2026-11-19"))) => 2
      "total, weeks and finish come from the whole schedule"
      (select-keys (sut/progress (sut/schedule cyc ex [] "2026-11-12")) [:total :weeks :finish])
      => {:total 15 :weeks 8 :finish "2027-01-04"}
      "an empty schedule is week 1 with no finish date"
      (sut/progress []) => {:done 0 :total 0 :week 1 :weeks 0 :finish nil})))

;; --- Plan setup --------------------------------------------------------------

(defn- lift [id l h] {:lift/exercise id :lift/light-kg l :lift/heavy-kg h})

(defn- one-day
  "A setup with one training day."
  [lifts days]
  {:setup/groups [{:setup/lifts lifts :setup/days days}]})

(def snatch+squat
  (one-day [(lift :kb/snatch 16 20) (lift :kb/goblet-squat 20 28)] [:tue :sat]))

(def split
  "Swings and cleans Monday and Thursday, presses and get-ups Tuesday and Friday."
  {:setup/groups [{:setup/lifts [(lift :kb/swing 16 24) (lift :kb/clean 16 24)] :setup/days [:mon :thu]}
                  {:setup/lifts [(lift :kb/press 16 24) (lift :kb/get-up 16 24)] :setup/days [:tue :fri]}]})

(defn- logged-athlete
  "The example athlete with session 0 logged on 2026-11-16."
  []
  (assoc model/athlete :athlete/log (log-session [] {})))

(specification {:covers {`winterval.engine/build-cycle "47635c,6f2b9d"
                         `winterval.engine/track-id    "efa039"
                         `winterval.engine/lift-tracks "bdcb31,d62ae6"}} "build-cycle"
  (let [c (sut/build-cycle ex snatch+squat)]
    (assertions
      "makes a light and a heavy track per lift"
      (set (keys (:cycle/tracks c))) => #{:snatch-light :snatch-heavy :goblet-squat-light :goblet-squat-heavy}
      "puts lift 1 heavy and lift 2 light on Day A, and swaps them on Day B"
      (mapv :day/slots (:cycle/week c)) => [[:snatch-heavy :goblet-squat-light] [:snatch-light :goblet-squat-heavy]]
      "uses the setup's days"
      (mapv :day/weekday (:cycle/week c)) => [:tue :sat]
      "uses the setup's bells"
      (mapv #(get-in c [:cycle/tracks % :track/kg]) [:snatch-light :snatch-heavy]) => [16 20]
      "starts the light track at the lift's default start"
      (get-in c [:cycle/tracks :snatch-light :track/advance :advance/start]) => {:sets 4 :rungs [5]}
      "keeps each heavy track below its own light track"
      (get-in c [:cycle/tracks :goblet-squat-heavy :track/advance]) => {:advance/type :below :advance/track :goblet-squat-light}
      "with three lifts, lift 3 is heavy on Day A again"
      (-> (sut/build-cycle ex (update-in snatch+squat [:setup/groups 0 :setup/lifts] conj (lift :kb/get-up 12 16)))
          :cycle/week
          first
          :day/slots
          peek) => :get-up-heavy
      "with one lift, Day A is heavy and Day B light"
      (mapv :day/slots (:cycle/week (sut/build-cycle ex (update-in snatch+squat [:setup/groups 0 :setup/lifts] subvec 0 1))))
      => [[:snatch-heavy] [:snatch-light]]
      "labels one training day's turns 1A and 1B"
      (mapv :day/label (:cycle/week c)) => ["1A" "1B"])
    (let [c4 (sut/build-cycle ex split)]
      (assertions
        "runs several training days in weekday order, numbered by training day"
        (mapv (juxt :day/label :day/weekday) (:cycle/week c4)) => [["1A" :mon] ["2A" :tue] ["1B" :thu] ["2B" :fri]]
        "swaps heavy and light between each training day's two weekdays"
        (mapv :day/slots (:cycle/week c4))
        => [[:swing-heavy :clean-light] [:press-heavy :get-up-light] [:swing-light :clean-heavy] [:press-light :get-up-heavy]]
        "tracks every lift of every training day"
        (count (:cycle/tracks c4)) => 8
        "starts the week on the first training day's first weekday"
        (mapv :day/weekday (:cycle/week (sut/build-cycle ex (assoc-in split [:setup/groups 0 :setup/days] [:wed :sat]))))
        => [:wed :fri :sat :tue]))))

(specification {:covers {`winterval.engine/setup-lifts "7a7d55"}} "setup-lifts"
  (assertions
    "lists every training day's lifts, in order"
    (mapv :lift/exercise (sut/setup-lifts split)) => [:kb/swing :kb/clean :kb/press :kb/get-up]))

(specification {:covers {`winterval.engine/week-plan    "9a1a51,a8fee8"
                         `winterval.engine/role-in-turn "ba53b7"}} "week-plan"
  (let [wk   (sut/week-plan split)
        on   (fn [wd] (some #(when (= wd (:weekday %)) (:sessions %)) wk))
        lift (fn [s] (mapv (juxt :exercise :role :kg) (:lifts s)))]
    (assertions
      "lists all seven weekdays from Monday"
      (mapv :weekday wk) => [:mon :tue :wed :thu :fri :sat :sun]
      "puts each training day on its two weekdays, labelled as on Today"
      (mapv (comp (partial mapv :label) on) [:mon :tue :thu :fri]) => [["1A"] ["2A"] ["1B"] ["2B"]]
      "leaves rest days empty"
      (mapv on [:wed :sat :sun]) => [[] [] []]
      "gives lift 1 heavy and lift 2 light on the first weekday, with their bells"
      (lift (first (on :mon))) => [[:kb/swing :heavy 24] [:kb/clean :light 16]]
      "swaps them on the second weekday"
      (lift (first (on :thu))) => [[:kb/swing :light 16] [:kb/clean :heavy 24]]
      "shows a draft's third weekday on a training day turning like its first"
      (let [fri (some #(when (= :fri (:weekday %)) (first (:sessions %)))
                      (sut/week-plan (sut/assign-day split :wed 1)))]
        [(:label fri) (:group fri) (mapv :role (:lifts fri))])
      => ["2A" 1 [:heavy :light]]
      "makes lift 3 heavy with lift 1, and swaps it too"
      [(sut/role-in-turn 2 0) (sut/role-in-turn 2 1)] => [:heavy :light]
      "shows both sessions on a weekday two training days share, so the clash is visible"
      (mapv :label (some #(when (= :thu (:weekday %)) (:sessions %))
                         (sut/week-plan (assoc-in split [:setup/groups 1 :setup/days] [:tue :thu]))))
      => ["1B" "2B"])))

(specification {:covers {`winterval.engine/day-label "397792"}} "day-label"
  (assertions
    "is the training day's number, then A for its first turn and B for its second"
    [(sut/day-label 0 0) (sut/day-label 0 1) (sut/day-label 1 1)] => ["1A" "1B" "2B"]
    "turns a draft's third weekday into A again"
    (sut/day-label 0 2) => "1A"))

(specification {:covers {`winterval.engine/assign-day "a61e81,281a30"}} "assign-day"
  (let [days (fn [d] (mapv :setup/days (:setup/groups d)))]
    (assertions
      "puts a rest weekday on a training day, keeping its weekdays in week order"
      (days (sut/assign-day split :wed 1)) => [[:mon :thu] [:tue :wed :fri]]
      "moves a weekday off the training day that had it"
      (days (sut/assign-day split :thu 1)) => [[:mon] [:tue :thu :fri]]
      "makes a weekday a rest day with nil"
      (days (sut/assign-day split :fri nil)) => [[:mon :thu] [:tue]]
      "keeps a training day on no weekday, with its lifts, so its card stays"
      (days (-> split (sut/assign-day :mon nil) (sut/assign-day :thu nil))) => [[] [:tue :fri]]
      "puts a weekday on a new training day that has none yet"
      (days (sut/assign-day (update split :setup/groups conj {:setup/lifts [] :setup/days []}) :sat 2))
      => [[:mon :thu] [:tue :fri] [:sat]]
      "leaves a training day alone when it already has the weekday, so its turns don't flip"
      (let [d (assoc-in split [:setup/groups 0 :setup/days] [:thu :mon])]
        (= d (sut/assign-day d :mon 0))) => true
      "sorts a training day's weekdays once it gains one"
      (days (sut/assign-day (assoc-in split [:setup/groups 0 :setup/days] [:thu]) :mon 0))
      => [[:mon :thu] [:tue :fri]])))

(specification {:covers {`winterval.engine/save-kind "9a9bb1,26fa6b"}} "save-kind"
  (assertions
    "is :same when nothing changed"
    (sut/save-kind ex split split) => :same
    "is :days when only weekdays moved, so progress is kept"
    (sut/save-kind ex split (assoc-in split [:setup/groups 0 :setup/days] [:wed :sat])) => :days
    "is :lifts when a bell changes, so progress is kept"
    (sut/save-kind ex split (assoc-in split [:setup/groups 0 :setup/lifts 0 :lift/heavy-kg] 28)) => :lifts
    "is :lifts for another variation programmed the same way, even with other weekdays"
    (sut/save-kind ex split (-> split
                                (assoc-in [:setup/groups 0 :setup/lifts 1 :lift/exercise] :kb/dead-clean)
                                (assoc-in [:setup/groups 0 :setup/days] [:wed :sat])))
    => :lifts
    "is :new for a variation programmed differently"
    (sut/save-kind ex split (assoc-in split [:setup/groups 0 :setup/lifts 0 :lift/exercise] :kb/one-arm-swing)) => :new
    "is :new for another exercise"
    (sut/save-kind ex split (assoc-in split [:setup/groups 0 :setup/lifts 1 :lift/exercise] :kb/snatch)) => :new
    "is :new when a training day goes, even if the other lifts stay"
    (sut/save-kind ex split (update split :setup/groups pop)) => :new))

(specification {:covers {`winterval.engine/reshape "d570d3,978d22"}} "reshape"
  (let [ex   (fn [d] (mapv (comp (partial mapv :lift/exercise) :setup/lifts) (:setup/groups d)))
        row  (lift :kb/row 16 20)
        one  (one-day [(lift :kb/swing 16 24)] [:mon])]
    (assertions
      "puts each training day on its layout's weekdays"
      (mapv :setup/days (:setup/groups (sut/reshape split [[:wed :sat] [:tue :fri]] 2 [])))
      => [[:wed :sat] [:tue :fri]]
      "keeps each training day's own lifts in their slots"
      (ex (sut/reshape split [[:mon :thu] [:tue :fri]] 2 [])) => [[:kb/swing :kb/clean] [:kb/press :kb/get-up]]
      "fills empty slots with lifts that no longer fit before spare ones"
      (ex (sut/reshape split [[:mon :thu]] 3 [row])) => [[:kb/swing :kb/clean :kb/press]]
      (ex (sut/reshape split [[:mon :thu] [:tue :fri] [:wed :sat]] 1 [row])) => [[:kb/swing] [:kb/press] [:kb/clean]]
      "takes spare lifts, in order, for the slots still empty"
      (ex (sut/reshape one [[:mon :thu] [:tue :fri]] 2 [(lift :kb/press 12 16) row (lift :kb/squat 16 24)]))
      => [[:kb/swing :kb/press] [:kb/row :kb/squat]])))

(specification {:covers {`winterval.engine/cycle-setup "3ba214,5d9d4f"}} "cycle-setup"
  (assertions
    "reads a hand-written cycle as one training day: lifts in Day A order with their bells, and the days"
    (sut/cycle-setup cyc)
    => (one-day [(lift :kb/swing 16 24) (lift :kb/clean-press 16 24)] [:mon :thu])
    "round-trips a built cycle"
    (sut/cycle-setup (sut/build-cycle ex snatch+squat)) => snatch+squat
    "round-trips several training days, whatever order their weekdays run in"
    (sut/cycle-setup (sut/build-cycle ex split)) => split
    (let [s (-> split
                (assoc-in [:setup/groups 0 :setup/days] [:thu :tue])
                ;; Day 2B (Sunday) comes before Day 2A (Monday) in the week
                (assoc-in [:setup/groups 1 :setup/days] [:mon :sun]))]
      (= s (sut/cycle-setup (sut/build-cycle ex s)))) => true))

(specification {:covers {`winterval.engine/setup-errors "85e0fa,3838b3"}} "setup-errors"
  (let [errs (fn [lifts days] (sut/setup-errors ex (one-day lifts days)))
        two  (fn [days2] (sut/setup-errors ex (assoc-in split [:setup/groups 1 :setup/days] days2)))]
    (assertions
      "is empty for a good split over two training days"
      (sut/setup-errors ex split) => []
      "asks for a training day"
      (sut/setup-errors ex {:setup/groups []}) => ["Add a training day."]
      "caps a plan at three training days"
      (first (sut/setup-errors ex {:setup/groups (vec (repeat 4 {:setup/lifts [] :setup/days [:mon :tue]}))}))
      => "Plan at most 3 training days, each done twice a week."
      "names the training day a problem is on when there are several"
      (sut/setup-errors ex (assoc-in split [:setup/groups 1 :setup/lifts] []))
      => ["Day 2: Pick at least one lift."]
      "names a lift that is on two training days"
      (sut/setup-errors ex (assoc-in split [:setup/groups 1 :setup/lifts 0] (lift :kb/swing 16 24)))
      => ["Two-hand swing is in the plan twice. Pick a different lift for one of them."]
      "needs each training day on exactly two weekdays, saying how to get there"
      (two [:tue]) => ["Day 2 is on one weekday. Tap a second weekday on its card."]
      (two [:tue :wed :fri]) => ["Day 2 is on 3 weekdays. Tap all but two to take them off."]
      (two []) => ["Day 2 has no weekdays. Tap two weekdays on its card."]
      (two [:tue :tue]) => ["Day 2 is on one weekday. Tap a second weekday on its card."]
      "needs a weekday to hold one training day"
      (two [:thu :fri]) => ["Thursday is picked for two training days. Pick another day for one of them."]
      "is empty for a good setup"
      (sut/setup-errors ex snatch+squat) => []
      "asks for at least one lift"
      (errs [] [:mon :thu]) => ["Pick at least one lift."]
      "caps a plan at three lifts"
      (count (errs (mapv #(lift % 16 24) [:kb/swing :kb/press :kb/row :kb/get-up]) [:mon :thu])) => 1
      "names a lift that appears twice"
      (errs [(lift :kb/press 12 16) (lift :kb/press 16 20)] [:mon :thu])
      => ["Press is in the plan twice. Pick a different lift for one of them."]
      "needs the heavy bell heavier than the light one"
      (errs [(lift :kb/row 24 24)] [:mon :thu])
      => ["Row: the heavy bell (24 kg) must be heavier than the light bell (24 kg)."]
      "needs two different days"
      (errs [(lift :kb/row 16 24)] [:mon :mon])
      => ["Day 1 is on one weekday. Tap a second weekday on its card."])))

(specification {:covers {`winterval.engine/change-plan "89b3d7,0c62a4"}} "change-plan"
  (let [a       (logged-athlete)
        cur     (sut/cycle-setup cyc)
        changed (sut/change-plan ex a snatch+squat "2026-11-20")]
    (assertions
      "does nothing when the setup is unchanged"
      (sut/change-plan ex a cur "2026-11-20") => {:athlete a :kind :same}
      "keeps the plan and its log when only the days change"
      (let [{a' :athlete k :kind} (sut/change-plan ex a (assoc-in cur [:setup/groups 0 :setup/days] [:tue :fri]) "2026-11-20")]
        [k (mapv :day/weekday (:cycle/week (:athlete/cycle a'))) (= (:athlete/log a) (:athlete/log a'))])
      => [:days [:tue :fri] true]
      "moves each training day's turns to their new weekdays, keeping the session order"
      (let [a4 (assoc a :athlete/cycle (sut/build-cycle ex split))
            s  (assoc-in split [:setup/groups 1 :setup/days] [:wed :sat])
            {a' :athlete k :kind} (sut/change-plan ex a4 s "2026-11-20")]
        [k (mapv (juxt :day/label :day/weekday) (:cycle/week (:athlete/cycle a')))])
      => [:days [["1A" :mon] ["2A" :wed] ["1B" :thu] ["2B" :sat]]]
      "starts a new plan when a lift moves to another training day"
      (let [a4 (assoc a :athlete/cycle (sut/build-cycle ex split))
            s  (-> split
                   (update-in [:setup/groups 0 :setup/lifts] pop)
                   (update-in [:setup/groups 1 :setup/lifts] conj (lift :kb/clean 16 24)))]
        (:kind (sut/change-plan ex a4 s "2026-11-20")))
      => :new
      "keeps the tracks and log when a lift turns into another variation with other bells"
      (let [a4  (assoc a :athlete/cycle (sut/build-cycle ex split))
            s   (-> split
                    (assoc-in [:setup/groups 0 :setup/lifts 1] (lift :kb/dead-clean 20 28))
                    (assoc-in [:setup/groups 0 :setup/days] [:wed :sat]))
            {a' :athlete k :kind} (sut/change-plan ex a4 s "2026-11-20")
            ts  (:cycle/tracks (:athlete/cycle a'))]
        [k (= (keys ts) (keys (:cycle/tracks (:athlete/cycle a4))))
         (select-keys (ts :clean-light) [:track/exercise :track/kg])
         (select-keys (ts :clean-heavy) [:track/exercise :track/kg])
         (= (:athlete/log a') (:athlete/log a4))
         (first (map :day/weekday (:cycle/week (:athlete/cycle a'))))
         (= s (sut/cycle-setup (:athlete/cycle a')))])
      => [:lifts true
          {:track/exercise :kb/dead-clean :track/kg 20}
          {:track/exercise :kb/dead-clean :track/kg 28}
          true :wed true]
      "starts a new plan with an empty log when lifts or bells change"
      [(:kind changed) (:athlete/cycle (:athlete changed)) (:athlete/log (:athlete changed))]
      => [:new (sut/build-cycle ex snatch+squat) []]
      "moves the old plan and its log to history with the end date"
      (peek (:athlete/history (:athlete changed)))
      => {:cycle cyc :log (:athlete/log a) :ended "2026-11-20" :reason :changed}
      "replaces an unstarted plan without adding history"
      (:athlete/history (:athlete (sut/change-plan ex model/athlete snatch+squat "2026-11-20"))) => [])))

(specification {:covers {`winterval.engine/plan-timeline "b07363,554fb5"
                         `winterval.engine/plan-row      "5ac6c6,eea80c"}} "plan-timeline"
  (let [a  (:athlete (sut/change-plan ex (logged-athlete) snatch+squat "2026-11-20"))
        tl (sut/plan-timeline ex a "2026-11-21")]
    (assertions
      "lists the current plan first, then history newest first"
      (mapv :current? tl) => [true false]
      "describes each plan by its setup"
      (mapv (comp :lift/exercise first sut/setup-lifts :setup) tl) => [:kb/snatch :kb/swing]
      "dates a past plan from its first logged lift to its end"
      (select-keys (second tl) [:started :ended :reason]) => {:started "2026-11-16" :ended "2026-11-20" :reason :changed}
      "leaves an unstarted current plan without dates"
      (select-keys (first tl) [:started :ended]) => {:started nil :ended nil}
      "counts fully logged sessions"
      (mapv :sessions tl) => [0 1]
      "orders several past plans newest first"
      (let [a2 (-> a
                   (assoc :athlete/log [(entry 0 :snatch-heavy
                                               (:rx (first (:slots (sut/today (:athlete/cycle a) ex [])))) :done)])
                   (#(:athlete (sut/change-plan ex % (sut/cycle-setup cyc) "2026-11-25"))))]
        (mapv (comp :lift/exercise first sut/setup-lifts :setup) (sut/plan-timeline ex a2 "2026-11-26")))
      => [:kb/swing :kb/snatch :kb/swing]
      "ends an old entry without an end date at its last logged lift"
      (:ended (second (sut/plan-timeline ex (update a :athlete/history (fn [h] (mapv #(dissoc % :ended :reason) h)))
                                         "2026-11-21")))
      => "2026-11-16")))

(specification {:covers {`winterval.model/exercises "49f681"}} "exercise catalog"
  (assertions
    "every lift starts at a shape its scheme can reach"
    (every? (fn [[_ e]] (some #{(get-in e [:exercise/program :program/start])}
                              (sut/shapes (get-in e [:exercise/program :program/scheme]))))
            ex) => true
    "every lift can be put in a plan and its cycle completes"
    (every? (fn [id] (seq (sut/plan (sut/build-cycle ex (one-day [(lift id 12 16)] [:mon :thu]))
                                    ex)))
            model/exercise-order) => true
    "the picker order lists every lift once"
    (sort model/exercise-order) => (sort (keys ex))
    "every variation belongs to one main exercise and takes its kind"
    (every? (fn [[_ e]] (= (:exercise/kind e)
                           (:family/kind (model/family-index (:exercise/family e)))))
            ex) => true
    "the main exercises are valid families with distinct ids"
    [(winterval.malli-specs/validate :winterval.malli-specs/families model/families)
     (apply distinct? (map :family/id model/families))] => [true true]
    "keeps the ids saved plans and logs already use"
    (every? ex [:kb/swing :kb/one-arm-swing :kb/clean :kb/snatch :kb/press :kb/clean-press
                :kb/push-press :kb/front-squat :kb/goblet-squat :kb/deadlift :kb/row :kb/get-up])
    => true
    "the main variation of each exercise comes first"
    (mapv (comp :exercise/id first :family/variations) model/families)
    => [:kb/swing :kb/clean :kb/snatch :kb/press :kb/goblet-squat :kb/deadlift :kb/row :kb/get-up]))

;; --- Missed days and extra sets ------------------------------------------------

(specification {:covers {`winterval.engine/schedule   "3117c6,ac6067"
                         `winterval.engine/sched-slot "bcf78f"
                         `winterval.engine/mark-late  "ab5eb7,fcb806"}} "schedule: missed days"
  (let [l0 (log-session [] {})]   ; Day A done Mon 16 Nov; Day B is due Thu 19
    (assertions
      "moves a missed session to today, marked with the day it was due"
      ((juxt :day :date :late-from) (second (sut/schedule cyc ex l0 "2026-11-20")))
      => ["B" "2026-11-20" "2026-11-19"]
      "puts the sessions after it on the training days that follow"
      ((juxt :day :date) (nth (sut/schedule cyc ex l0 "2026-11-20") 2)) => ["A" "2026-11-23"]
      "puts only one session on today, even after two weeks off"
      (mapv :date (take 3 (rest (sut/schedule cyc ex l0 "2026-11-30"))))
      => ["2026-11-30" "2026-12-03" "2026-12-07"]
      "keeps the missed mark once the late session is logged"
      (:late-from (second (sut/schedule cyc ex (into l0 (map #(assoc % :log/date "2026-11-20"))
                                                     (drop 2 (log-session l0 {})))
                                        "2026-11-21")))
      => "2026-11-19"
      "doesn't count a session as late when the one before it was done on its weekday"
      ;; Day A done on Thu 19 instead of Mon: Day B is next due Thu 26, so Fri 20 isn't late
      (:late-from (second (sut/schedule cyc ex (mapv #(assoc % :log/date "2026-11-19") l0) "2026-11-20")))
      => nil
      "is not late on its own day"
      (:late-from (second (sut/schedule cyc ex l0 "2026-11-19"))) => nil
      "is never late before training starts"
      (:late-from (first (sut/schedule cyc ex [] "2026-11-20"))) => nil
      "never skips the missed session: Today still offers it"
      (:day/label (:day (sut/today cyc ex l0))) => "B"
      "carries adjusted sets from the log into the schedule"
      (:sets (first (:slots (first (sut/schedule cyc ex (sut/adjust-sets l0 0 :swing-heavy 2) "2026-11-20")))))
      => 4)))

(specification {:covers {`winterval.engine/next-training-day "6f3907,5e3ccc"}} "next-training-day"
  (let [c4  (sut/build-cycle ex split)          ; Mon Tue Thu Fri
        day sut/date->day]
    (assertions
      "is the day itself when it is a training day"
      (sut/day->date (sut/next-training-day c4 (day "2026-11-17"))) => "2026-11-17"
      "is the next of any of the plan's weekdays"
      (sut/day->date (sut/next-training-day c4 (day "2026-11-18"))) => "2026-11-19"
      "wraps into the next week"
      (sut/day->date (sut/next-training-day c4 (day "2026-11-21"))) => "2026-11-23")))

(specification {:covers {`winterval.engine/backup-due "540400,8b6596"}} "backup-due"
  (let [logged   (assoc model/athlete :athlete/log (log-session [] {}))
        archived (assoc model/athlete :athlete/history [{:cycle cyc :log (log-session [] {})}])]
    (assertions
      "says nothing while nothing is logged"
      (sut/backup-due model/athlete nil "2026-11-20") => nil
      "counts lifts logged in an earlier plan"
      (sut/backup-due archived nil "2026-11-20") => :never
      "is :never when there has been no backup"
      (sut/backup-due logged nil "2026-11-20") => :never
      "says nothing while the last backup is under a week old"
      (sut/backup-due logged "2026-11-14" "2026-11-20") => nil
      "gives the days since the last backup once it is a week old"
      (sut/backup-due logged "2026-11-13" "2026-11-20") => 7
      (sut/backup-due logged "2026-10-21" "2026-11-20") => 30)))

(specification "schedule: a split over two training days"
  (let [c4     (sut/build-cycle ex split)
        log-on (fn [log date]
                 (let [{:keys [session slots]} (sut/today c4 ex log)]
                   (into log (for [{:keys [track rx]} slots]
                               {:log/date date :log/session session :log/track (:track/id track)
                                :log/rx rx :log/outcome :done}))))
        days   (fn [log today] (mapv (juxt :day :date :late-from) (take 5 (sut/schedule c4 ex log today))))
        mon    (log-on [] "2026-11-16")]
    (assertions
      "runs each training day on its two weekdays"
      (days [] "2026-11-16")
      => [["1A" "2026-11-16" nil] ["2A" "2026-11-17" nil] ["1B" "2026-11-19" nil]
          ["2B" "2026-11-20" nil] ["1A" "2026-11-23" nil]]
      "a missed day waits for today, and the next sessions take the training days after it"
      (days mon "2026-11-18")
      => [["1A" "2026-11-16" nil] ["2A" "2026-11-18" "2026-11-17"] ["1B" "2026-11-19" nil]
          ["2B" "2026-11-20" nil] ["1A" "2026-11-23" nil]]
      "an extra day moves the next sessions up a training day"
      (days (-> mon (log-on "2026-11-17") (log-on "2026-11-18")) "2026-11-18")
      => [["1A" "2026-11-16" nil] ["2A" "2026-11-17" nil] ["1B" "2026-11-18" nil]
          ["2B" "2026-11-19" nil] ["1A" "2026-11-20" nil]]
      "after a missed Thursday, the next session is due on the next training day, not its own weekday"
      ;; 1B done late on Fri 20, so 2B is due Mon 23; on Wed 25 it is overdue
      (let [shifted (-> mon (log-on "2026-11-17") (log-on "2026-11-20"))]
        [(nth (days shifted "2026-11-25") 3)
         (nth (days (log-on shifted "2026-11-24") "2026-11-24") 3)])
      => [["2B" "2026-11-25" "2026-11-23"] ["2B" "2026-11-24" "2026-11-23"]])))

(specification {:covers {`winterval.engine/adjust-sets "3f4715,308958"
                         `winterval.engine/sets-done   "ba1e6e"}} "adjust-sets"
  ;; swing heavy in session 0 is prescribed 2 sets
  (let [l0   (log-session [] {})
        up   (sut/adjust-sets l0 0 :swing-heavy 2)
        down (sut/adjust-sets l0 0 :swing-heavy -1)]
    (assertions
      "sets done are the prescription's until adjusted"
      (sut/sets-done (first l0)) => 2
      "adjusts up from the prescription, staying Done"
      ((juxt sut/sets-done :log/outcome) (first up)) => [4 :done]
      "fewer sets than prescribed makes the lift Partial"
      ((juxt sut/sets-done :log/outcome) (first down)) => [1 :partial]
      "back up to the prescription makes it Done again, as it was"
      (sut/adjust-sets down 0 :swing-heavy 1) => l0
      "goes down to 0 sets, never below"
      (sut/sets-done (first (sut/adjust-sets l0 0 :swing-heavy -9))) => 0
      "a lift adjusted below its prescription repeats the step next time"
      (:kind (sut/next-step cyc ex (sut/adjust-sets l0 0 :cp-light -1) :cp-light)) => :repeat
      "adjusting back to the prescription leaves the log as it was"
      (sut/adjust-sets up 0 :swing-heavy -2) => l0
      "leaves other entries alone"
      (second up) => (second l0)
      "touches only that session's entry for the lift"
      (let [l3 (-> l0 (log-session {}) (log-session {}))]   ; swing-heavy in sessions 0 and 2
        (sut/sets-done (first (sut/adjust-sets l3 2 :swing-heavy 3))))
      => 2
      "sets above the prescription don't change the next one"
      (sut/today cyc ex up) => (sut/today cyc ex l0))))

(specification {:covers {`winterval.engine/set-note "d9adfc,279da1"}} "set-note"
  (let [l0 (log-session [] {})
        n  (sut/set-note l0 0 :swing-heavy "  grip slipped on set 2 ")]
    (assertions
      "notes that lift's entry, trimmed"
      (:log/note (first n)) => "grip slipped on set 2"
      "leaves other entries alone"
      (second n) => (second l0)
      "touches only that session's entry for the lift"
      (let [l3 (-> l0 (log-session {}) (log-session {}))]   ; swing-heavy in sessions 0 and 2
        (:log/note (first (sut/set-note l3 2 :swing-heavy "x"))))
      => nil
      "replaces an earlier note"
      (:log/note (first (sut/set-note n 0 :swing-heavy "felt easy"))) => "felt easy"
      "a blank note removes it, leaving the log as it was"
      (sut/set-note n 0 :swing-heavy "   ") => l0
      "keeps at most 500 characters"
      (count (:log/note (first (sut/set-note l0 0 :swing-heavy (apply str (repeat 600 "a")))))) => 500
      "shows in the schedule with its lift"
      (:note (first (:slots (first (sut/schedule cyc ex n "2026-11-16"))))) => "grip slipped on set 2")))

(specification {:covers {`winterval.engine/set-effort "224e69"}} "set-effort"
  (let [l0 (log-session [] {})
        d  (sut/set-effort l0 0 :swing-heavy 7)]
    (assertions
      "rates that lift's entry"
      (:log/effort (first d)) => 7
      "leaves other entries alone"
      (second d) => (second l0)
      "touches only that session's entry for the lift"
      (let [l3 (-> l0 (log-session {}) (log-session {}))]   ; swing-heavy in sessions 0 and 2
        (:log/effort (first (sut/set-effort l3 2 :swing-heavy 3))))
      => nil
      "replaces an earlier rating"
      (:log/effort (first (sut/set-effort d 0 :swing-heavy 9))) => 9
      "nil clears it, leaving the log as it was"
      (sut/set-effort d 0 :swing-heavy nil) => l0
      "shows in the schedule with its lift"
      (:effort (first (:slots (first (sut/schedule cyc ex d "2026-11-16"))))) => 7)))

(specification {:covers {`winterval.engine/actual-rx "9a34b9" `winterval.engine/actual-diff "75e315"
                         `winterval.engine/set-actual "d7dfdd,499c0b"}} "plan vs actual on a log entry"
  (let [l0 (log-session [] {})
        rx (:log/rx (first l0))                       ; swing-heavy: 24 kg
        l1 (sut/set-actual l0 0 :swing-heavy {:rx/kg 20})]
    (assertions
      "keeps only what differs from the prescription"
      (sut/actual-diff rx {:rx/kg 20 :rx/exercise (:rx/exercise rx)}) => {:rx/kg 20}
      (sut/actual-diff rx {:rx/kg (:rx/kg rx)}) => nil
      "records another bell on that lift's entry only"
      (:log/actual (first l1)) => {:rx/kg 20}
      (second l1) => (second l0)
      "adds a variation on top of an earlier bell change"
      (:log/actual (first (sut/set-actual l1 0 :swing-heavy {:rx/exercise :kb/one-arm-swing})))
      => {:rx/kg 20 :rx/exercise :kb/one-arm-swing}
      "drops the change once it's back at the prescription, or with nil"
      (sut/set-actual l1 0 :swing-heavy {:rx/kg (:rx/kg rx)}) => l0
      (sut/set-actual l1 0 :swing-heavy nil) => l0
      "an entry was done as prescribed, with any change applied"
      (sut/actual-rx (first l0)) => rx
      (sut/actual-rx (first l1)) => (assoc rx :rx/kg 20)
      "progression follows the prescription, not the bell actually used"
      (sut/today cyc ex l1) => (sut/today cyc ex l0)
      "shows in the schedule with its lift"
      (:actual (first (:slots (first (sut/schedule cyc ex l1 "2026-11-16"))))) => {:rx/kg 20})))

(specification {:covers {`winterval.engine/swappable? "6b6852"}} "swappable?"
  (assertions
    "a variation of the same exercise, programmed the same way"
    (sut/swappable? ex :kb/clean :kb/dead-clean) => true
    "not one programmed differently"
    (sut/swappable? ex :kb/swing :kb/one-arm-swing) => false
    "not another exercise, even programmed the same way"
    (sut/swappable? ex :kb/clean :kb/snatch) => false
    "not an unknown one"
    (sut/swappable? ex :kb/clean :kb/nope) => false))

(specification {:covers {`winterval.engine/plan-vs-done "782da3,0a0f7d"}} "plan-vs-done"
  (let [l  (-> (log-session [] {})
               (sut/set-actual 0 :swing-heavy {:rx/kg 20})
               (sut/adjust-sets 0 :swing-heavy -1))
        d  (sut/plan-vs-done ex cyc l)
        sw (first (filter #(= :swing-heavy (:track %)) d))
        rx (:log/rx (first l))]
    (assertions
      "has a row per lift of the plan, in week order"
      (mapv :track d) => [:swing-heavy :cp-light :swing-light :cp-heavy]
      "counts the logged sessions and those done differently"
      ((juxt :sessions :changed) sw) => [1 1]
      ((juxt :sessions :changed) (first (filter #(= :cp-light (:track %)) d))) => [1 0]
      "planned work is the prescription; done work uses the bell and sets actually done"
      ((juxt :planned-kg :done-kg) sw)
      => [(long (sut/work-kg :bilateral 24 (sut/rx-shape rx)))
          (long (sut/work-kg :bilateral 20 (update (sut/rx-shape rx) :sets dec)))]
      "keeps the last session as done and as planned"
      ((juxt :last :last-plan) sw) => [(assoc rx :rx/kg 20) rx]
      "a lift not logged yet has nothing"
      (select-keys (first (filter #(= :swing-light (:track %)) d)) [:sessions :planned-kg :last])
      => {:sessions 0 :planned-kg 0 :last nil})))

;; --- Work over time, across plans ----------------------------------------------

(def a1 (assoc model/athlete :athlete/log (log-session [] {})))   ; Day A done Mon 16 Nov
(def a2
  "a1, then a new plan (snatch + squat) from Fri 20 Nov, its Day A done Mon 23 Nov"
  (let [changed (:athlete (sut/change-plan ex a1 snatch+squat "2026-11-20"))
        c2      (:athlete/cycle changed)
        {:keys [session slots]} (sut/today c2 ex [])]
    (assoc changed :athlete/log (vec (for [{:keys [track rx]} slots]
                                       (assoc (entry session (:track/id track) rx :done)
                                              :log/date "2026-11-23"))))))

(specification {:covers {`winterval.engine/week-start "0fb1e0"}} "week-start"
  (assertions
    "is the Monday on or before the day"
    (map #(sut/day->date (sut/week-start (sut/date->day %))) ["2026-11-16" "2026-11-19" "2026-11-22"])
    => ["2026-11-16" "2026-11-16" "2026-11-16"]))

(specification {:covers {`winterval.engine/work-weeks "f6e58d,4f18f1"
                         `winterval.engine/rx-work    "8dc074,38878f"}} "work-weeks"
  (let [wks (sut/work-weeks ex a2 "2026-11-23" "2026-11-23")]
    (assertions
      "counts kg moved by the sets done: swing 24 kg × 20 + clean & press 16 kg × 36"
      (first wks) => {:start "2026-11-16" :done 1056 :planned 0 :asked 1056}
      "adds every plan's log into the same weeks: the old plan's week, then the new one's"
      (mapv :done (take 3 wks)) => [1056 900 0]
      "counts only the current plan's unlogged sessions as planned: Day B Tue 24, Day A Sat 28"
      (second wks) => {:start "2026-11-23" :done 900 :planned 2120 :asked 3020}
      "keeps empty weeks, so a break shows as a gap: the missed Day B and the next Day A plan into Tue 1 Dec's week"
      (mapv (juxt :start :done :planned) (take 3 (sut/work-weeks ex a1 "2026-12-01" "2026-12-01")))
      => [["2026-11-16" 1056 0] ["2026-11-23" 0 0] ["2026-11-30" 0 2416]]
      "keeps a missed session's ask in the week it was due: Day B, due Thu 19 Nov, is still under that week's line"
      ((juxt :done :asked) (first (sut/work-weeks ex a1 "2026-12-01" "2026-12-01"))) => [1056 1984]
      "and a whole missed week's ask under its own line, while the work moves on to be done later"
      ((juxt :done :planned :asked) (second (sut/work-weeks ex a1 "2026-12-01" "2026-12-01"))) => [0 0 3024]
      "counts a session due on its own weekday: Days A and B both on Mon 16 Nov leave the next Day A due Mon 23, not late"
      (let [l2 (-> [] (log-session {}) (log-session {}))
            l3 (into l2 (map #(assoc % :log/date "2026-11-23") (drop (count l2) (log-session l2 {}))))]
        (mapv (juxt :done :asked) (take 2 (sut/work-weeks ex (assoc model/athlete :athlete/log l3) "2026-11-24" "2026-11-24"))))
      => [[1984 1984] [1488 3024]]
      "asks what the plan prescribed, whatever was done: one set fewer leaves the plan's figure"
      ((juxt :done :asked) (first (sut/work-weeks ex (update a1 :athlete/log sut/adjust-sets 0 :swing-heavy -1) "2026-11-16" "2026-11-16")))
      => [816 1984]
      "counts the sets actually logged: one set fewer is less work"
      (< (:done (first (sut/work-weeks ex (update a1 :athlete/log sut/adjust-sets 0 :swing-heavy -1) "2026-11-16" "2026-11-16")))
         1056) => true
      "counts the bell actually used: swings with 20 kg instead of 24 is 20 × 20 kg less"
      (:done (first (sut/work-weeks ex (update a1 :athlete/log sut/set-actual 0 :swing-heavy {:rx/kg 20}) "2026-11-16" "2026-11-16")))
      => 976
      "a fresh athlete has only planned work"
      (:done (first (sut/work-weeks ex model/athlete "2026-11-14" "2026-11-14"))) => 0
      "has no effort for a week with no rated lifts"
      (contains? (first wks) :effort) => false
      "averages the week's effort ratings to one decimal"
      (:effort (first (sut/work-weeks ex (-> a1
                                             (update :athlete/log sut/set-effort 0 :swing-heavy 6)
                                             (update :athlete/log sut/set-effort 0 :cp-light 7))
                                      "2026-11-16" "2026-11-16"))) => 6.5)
    (let [fwks (sut/work-weeks ex model/athlete "2026-11-12" "2028-11-12")
          [cur ahead] (split-with #(not (contains? % :forecast)) fwks)]
      (assertions
        "forecasts only past the current plan: its last week, Mon 4 Jan, has none"
        (:start (last cur)) => "2027-01-04"
        "forecasts the next plan from its first session, the Monday after"
        (first ahead) => {:start "2027-01-11" :done 0 :planned 0 :asked 0 :forecast 2512}
        "forecasts every week after it, done and planned nothing"
        (every? #(and (:forecast %) (zero? (:done %)) (zero? (:planned %))) ahead) => true
        "runs through the week holding the horizon"
        (:start (last fwks)) => "2028-11-06"
        "keeps the weeks contiguous"
        (every? (fn [[a b]] (= 7 (- (sut/date->day (:start b)) (sut/date->day (:start a))))) (partition 2 1 fwks)) => true
        "forecasts more work as the bells go up: the next plan's first week, against one a year on"
        (< (:forecast (first ahead)) (:forecast (nth ahead 52))) => true
        "leaves the weeks as they were with the horizon today"
        (mapv :start (sut/work-weeks ex model/athlete "2026-11-12" "2026-11-12")) => (mapv :start cur)))))

(specification {:covers {`winterval.engine/effort-avg "2b435a"}} "effort-avg"
  (let [l (:athlete/log a1)]
    (assertions
      "is nil when no lift is rated"
      (sut/effort-avg l) => nil
      "averages only the rated lifts"
      (sut/effort-avg (sut/set-effort l 0 :swing-heavy 6)) => 6.0
      "keeps one decimal"
      (sut/effort-avg (-> l (sut/set-effort 0 :swing-heavy 6) (sut/set-effort 0 :cp-light 7))) => 6.5)))

(specification {:covers {`winterval.engine/plan-weeks "102626,f2a2c9"}} "plan-weeks"
  (let [l0 (log-session [] {})]   ; Day A done Mon 16 Nov
    (assertions
      "is one entry per plan week, numbered as Train counts them"
      (mapv :week (sut/plan-weeks ex (sut/schedule cyc ex [] "2026-11-12"))) => [1 2 3 4 5 6 7 8]
      "asks the kg of every session in the week, logged or not: Day A 1056 + Day B 928"
      (:asked (first (sut/plan-weeks ex (sut/schedule cyc ex [] "2026-11-12")))) => 1984
      "does nothing before anything is logged"
      (:done (first (sut/plan-weeks ex (sut/schedule cyc ex [] "2026-11-12")))) => 0
      "counts a logged session's kg as done: swing 24 kg × 20 + clean & press 16 kg × 36"
      (first (sut/plan-weeks ex (sut/schedule cyc ex l0 "2026-11-16"))) => {:week 1 :asked 1984 :done 1056}
      "counts the sets done: one swing set fewer is 240 kg less"
      (:done (first (sut/plan-weeks ex (sut/schedule cyc ex (sut/adjust-sets l0 0 :swing-heavy -1) "2026-11-16"))))
      => 816
      "is empty for an empty schedule"
      (sut/plan-weeks ex []) => [])))

(specification {:covers {`winterval.engine/rep-weeks "37666d,1395e5"}} "rep-weeks"
  (let [wk1 (fn [a fam] (first (sut/rep-weeks ex a "2026-11-16" fam "2026-11-16")))
        l0  (:athlete/log a1)]
    (assertions
      "counts the reps logged this week as done, the rest of the week's as planned"
      (wk1 a1 :swing) => {:start "2026-11-16" :done 20 :planned 40 :asked 60}
      "counts one-arm lifts on both sides, and only the asked main exercise"
      (wk1 a1 :press) => {:start "2026-11-16" :done 36 :planned 12 :asked 48}
      "counts the sets actually done"
      (:done (wk1 (assoc a1 :athlete/log (sut/adjust-sets l0 0 :swing-heavy -1)) :swing)) => 10
      "counts another variation of the same exercise, done on the day"
      (:done (wk1 (assoc a1 :athlete/log (sut/set-actual l0 0 :swing-heavy {:rx/exercise :kb/double-swing})) :swing)) => 20
      "has the same weeks as work per week"
      (mapv :start (sut/rep-weeks ex a2 "2026-11-23" :swing "2026-11-23")) => (mapv :start (sut/work-weeks ex a2 "2026-11-23" "2026-11-23"))
      "averages only the asked exercise's effort: the clean & press rating is left out of swings"
      (:effort (wk1 (assoc a1 :athlete/log (-> l0 (sut/set-effort 0 :swing-heavy 6) (sut/set-effort 0 :cp-light 9))) :swing)) => 6.0
      "forecasts the asked exercise's reps only: the next plan's first week has 30 presses a side"
      (:forecast (first (filter :forecast (sut/rep-weeks ex model/athlete "2026-11-12" :press "2027-06-01")))) => 60
      "forecasts zero reps of an exercise the plans leave out"
      (set (keep :forecast (sut/rep-weeks ex model/athlete "2026-11-12" :snatch "2027-06-01"))) => #{0})))

(specification {:covers {`winterval.engine/rx-minutes "9b3600,6ab844" `winterval.engine/ladder-minutes "cb4b2b"
                         `winterval.engine/minute-weeks "e1b3e5,193a42" `winterval.engine/weekly "6f425c,65f059"}} "minutes"
  (assertions
    "a set a minute on the minute"
    (sut/rx-minutes ex (rx 24 4 [10] model/emom) 4) => 4
    "ladders with rest: each ladder's length plus the rest between them"
    (sut/rx-minutes ex (rx 16 3 [3 2 1] model/rest-60) 3) => 5.75
    "plain sets with rest: half a minute's work each without a pace"
    (sut/rx-minutes ex (assoc (rx 16 3 [5] model/rest-60) :rx/exercise :kb/row) 3) => 3.5
    "a lift with a pace takes its reps at that pace: 5 swings at 36 a minute"
    (sut/rx-minutes ex (rx 16 3 [5] model/rest-60) 3) => (- (* 3 (+ 5/36 1)) 1)
    "no sets take no time"
    (sut/rx-minutes ex (rx 16 3 [3 2 1] model/rest-60) 0) => 0
    "per week, rounded: done from what was logged, planned from the rest"
    (first (sut/minute-weeks ex a1 "2026-11-16" "2026-11-16")) => {:start "2026-11-16" :done 8 :planned 5 :asked 13}
    "forecasts minutes for the same weeks as work"
    (mapv :start (filter :forecast (sut/minute-weeks ex model/athlete "2026-11-12" "2027-06-01")))
    => (mapv :start (filter :forecast (sut/work-weeks ex model/athlete "2026-11-12" "2027-06-01")))))

(defn lift-kg
  "A setup's bells, lift by lift: [exercise light heavy]."
  [setup]
  (mapv (juxt :lift/exercise :lift/light-kg :lift/heavy-kg) (sut/setup-lifts setup)))

(defn setup-of [& lifts]
  {:setup/groups [{:setup/lifts (mapv (fn [[ex l h]] {:lift/exercise ex :lift/light-kg l :lift/heavy-kg h}) lifts)
                   :setup/days  [:mon :thu]}]})

(specification {:covers {`winterval.engine/step-up "741552,2bb329"}} "step-up"
  (assertions
    "moves each bell to the next size sold"
    (lift-kg (sut/step-up (setup-of [:kb/swing 16 24] [:kb/clean-press 26 28])))
    => [[:kb/swing 18 26] [:kb/clean-press 28 32]]
    "goes 4 kg at a time past 28"
    (lift-kg (sut/step-up (setup-of [:kb/swing 28 32]))) => [[:kb/swing 32 36]]
    "stops the heavy bell at 48 and keeps the light one below it"
    (lift-kg (sut/step-up (setup-of [:kb/swing 40 44]))) => [[:kb/swing 44 48]]
    "repeats a lift already at the top"
    (lift-kg (sut/step-up (setup-of [:kb/swing 44 48]))) => [[:kb/swing 44 48]]
    "keeps the weekdays"
    (get-in (sut/step-up (setup-of [:kb/swing 16 24])) [:setup/groups 0 :setup/days]) => [:mon :thu]))

(specification {:covers {`winterval.engine/chained-schedules "fc53b9,10d585"}} "chained-schedules"
  (let [chain  (sut/chained-schedules ex cyc "2027-01-05" "2028-12-01")
        firsts (map first chain)
        kg     (fn [sched id] (some #(when (= id (:track %)) (:rx/kg (:rx %))) (mapcat :slots sched)))]
    (assertions
      "starts the first plan on its first day's weekday from the given day on: Day 1A's Monday"
      (:date (first firsts)) => "2027-01-11"
      "starts each next plan after the one before finishes"
      (every? (fn [[a b]] (< (sut/date->day (:date (peek a))) (sut/date->day (:date (first b)))))
              (partition 2 1 chain))
      => true
      "projects every session, each plan from its first session"
      [(every? :projected? (apply concat chain)) (set (map :session firsts))] => [true #{0}]
      "goes one bell size up each plan: swings heavy 26, 28, 32, ..."
      (mapv #(kg % :swing-heavy) (take 4 chain)) => [26 28 32 36]
      "keeps repeating the top bell once there"
      (set (map #(kg % :swing-heavy) (drop 7 chain))) => #{48}
      "ends with the last plan to start by the horizon, which may run past it"
      ((juxt #(<= (sut/date->day (:date (first (peek %)))) (sut/date->day "2028-12-01"))
             #(> (sut/date->day (:date (peek (peek %)))) (sut/date->day "2028-12-01")))
       chain)
      => [true true]
      "is empty when the horizon is before the start"
      (sut/chained-schedules ex cyc "2027-01-05" "2027-01-01") => [])))

(specification {:covers {`winterval.engine/plan-changes "814620,44c79c"}} "plan-changes"
  (assertions
    "marks the day each later plan took over, with its lifts"
    (sut/plan-changes ex a2 "2026-11-23") => [{:date "2026-11-20" :lifts ["Snatch" "Goblet squat"]}]
    "is empty while there has only been one plan"
    (sut/plan-changes ex a1 "2026-11-16") => []))

(specification {:covers {`winterval.engine/plan-for-week "46069d,8e055c"}} "plan-for-week"
  (let [;; Sat 5 Dec: a plan run 23 Nov - 5 Dec, replaced today, nothing logged yet
        fresh [{:started nil :ended nil}
               {:started "2026-11-23" :ended "2026-12-05"}
               {:started "2026-11-02" :ended "2026-11-22"}]
        this  "2026-11-30"]
    (assertions
      "gives this week and every later one to the current plan, even with nothing logged in it"
      (map #(sut/plan-for-week fresh this %) ["2026-11-30" "2026-12-07" "2027-01-04"]) => [0 0 0]
      "gives an earlier week to the plan that was running then, by its own first log"
      (map #(sut/plan-for-week fresh this %) ["2026-11-23" "2026-11-16" "2026-11-02"]) => [1 2 2]
      "gives weeks before every plan to the oldest one"
      (sut/plan-for-week fresh this "2026-10-05") => 2
      "a current plan with nothing logged owns past weeks from the day it replaced the old one"
      (sut/plan-for-week [{:started nil :ended nil} {:started "2026-11-02" :ended "2026-11-18"}]
                         "2026-11-30" "2026-11-16") => 0
      "a current plan with logs owns past weeks from its first log"
      (map #(sut/plan-for-week [{:started "2026-11-24" :ended nil} {:started "2026-11-02" :ended "2026-11-22"}]
                               this %) ["2026-11-23" "2026-11-16"]) => [0 1]
      "with one plan, every week is its"
      (sut/plan-for-week [{:started nil :ended nil}] this "2026-01-05") => 0)))
