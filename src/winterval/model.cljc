(ns winterval.model
  "Example data for Wildman-style 'nerd math' kettlebell programming: swings +
  clean & press on a 16/24 kg pair. Schemas live in winterval.malli-specs.

  Layers, from static to dynamic:
    Exercise      what a movement is (ballistic/grind, sidedness, rate)
    Prescription  one log line: exercise kg x sets x rungs, timing
    Scheme        how prescriptions grow (volume / ladder / density)
    Track         one lift at one bell in one role (light or heavy)
    Cycle         tracks + weekly day template, runs until light tracks top out
    Log           what actually happened; drives advance/repeat")

(def emom {:timing/type :emom})
(def rest-60 {:timing/type :fixed-rest :timing/rest-s 60})

;; --- Default programming per kind of lift --------------------------------------
;; A light track starts at :program/start and walks the scheme every
;; :program/every Done sessions; its heavy track stays below it.

(defn- ballistic
  "EMOM sets of `rungs`, 4 -> 10 sets, a set added every second light day."
  [rungs]
  {:program/scheme {:scheme/type :volume :scheme/rungs rungs :scheme/max-sets 10}
   :program/timing emom
   :program/start  {:sets 4 :rungs rungs}
   :program/every  2})

(def ^:private ladders
  "Reverse ladders 3x(3-2-1) up to 5-rung ladders, 60 s rest."
  {:program/scheme {:scheme/type :ladder :scheme/start-top 3 :scheme/max-top 5 :scheme/max-ladders 5}
   :program/timing rest-60
   :program/start  {:sets 3 :rungs [3 2 1]}
   :program/every  1})

(defn- sets-of
  "Straight sets of `rungs`, `start` -> `max` sets, a set added every light day."
  [rungs start max rest-s]
  {:program/scheme {:scheme/type :volume :scheme/rungs rungs :scheme/max-sets max}
   :program/timing {:timing/type :fixed-rest :timing/rest-s rest-s}
   :program/start  {:sets start :rungs rungs}
   :program/every  1})

(defn- variation
  "One way to do a main exercise. `id` is what plans and logs store, so ids
  never change once shipped; `nm` is the full name, `short` the picker label."
  [id nm short sided program & [extra]]
  (merge {:exercise/id id :exercise/name nm :exercise/variation short
          :exercise/sided sided :exercise/program program}
         extra))

;; press is the limiting reagent of clean & press -> treated as a grind
(def families
  "The core kettlebell exercises, each a main exercise with its variations,
  main variation first. Ballistics are trained EMOM for volume; grinds with
  ladders or straight sets and rest."
  [{:family/id :swing :family/name "Swing" :family/kind :ballistic
    :family/variations
    [(variation :kb/swing "Two-hand swing" "Two-hand" :bilateral (ballistic [10]) {:exercise/rate-per-min 36})
     (variation :kb/one-arm-swing "One-arm swing" "One-arm" :alternating (ballistic [5]))
     (variation :kb/hand-to-hand-swing "Hand-to-hand swing" "Hand-to-hand" :bilateral (ballistic [10]))
     (variation :kb/double-swing "Double swing" "Double (two bells)" :bilateral (ballistic [5]))]}
   {:family/id :clean :family/name "Clean" :family/kind :ballistic
    :family/variations
    [(variation :kb/clean "Clean" "Single" :alternating (ballistic [5]))
     (variation :kb/dead-clean "Dead clean" "Dead (from the floor)" :alternating (ballistic [5]))
     (variation :kb/double-clean "Double clean" "Double (two bells)" :bilateral (ballistic [5]))]}
   {:family/id :snatch :family/name "Snatch" :family/kind :ballistic
    :family/variations
    [(variation :kb/snatch "Snatch" "Single" :alternating (ballistic [5]))
     (variation :kb/half-snatch "Half snatch" "Half (lower to rack)" :alternating (ballistic [5]))
     (variation :kb/double-snatch "Double snatch" "Double (two bells)" :bilateral (ballistic [5]))]}
   {:family/id :press :family/name "Press" :family/kind :grind
    :family/variations
    [(variation :kb/press "Press" "Strict" :alternating ladders)
     (variation :kb/clean-press "Clean & press" "Clean & press" :alternating ladders
                {:exercise/harder [:kb/snatch-press :kb/clean-squat-press]})
     (variation :kb/push-press "Push press" "Push press" :alternating ladders)
     (variation :kb/bottoms-up-press "Bottoms-up press" "Bottoms-up" :alternating ladders)
     (variation :kb/double-press "Double press" "Double (two bells)" :bilateral ladders)
     (variation :kb/double-clean-press "Double clean & press" "Double clean & press" :bilateral ladders)]}
   {:family/id :squat :family/name "Squat" :family/kind :grind
    :family/variations
    [(variation :kb/goblet-squat "Goblet squat" "Goblet" :bilateral (sets-of [5] 3 5 60))
     (variation :kb/front-squat "Front squat" "Front (one bell)" :alternating ladders)
     (variation :kb/double-front-squat "Double front squat" "Double front (two bells)" :bilateral ladders)]}
   {:family/id :deadlift :family/name "Deadlift" :family/kind :grind
    :family/variations
    [(variation :kb/deadlift "Deadlift" "Two-hand" :bilateral (sets-of [10] 3 5 60))
     (variation :kb/suitcase-deadlift "Suitcase deadlift" "Suitcase (one side)" :alternating (sets-of [8] 3 5 60))
     (variation :kb/single-leg-deadlift "Single-leg deadlift" "Single-leg" :alternating (sets-of [8] 3 5 60))]}
   {:family/id :row :family/name "Row" :family/kind :grind
    :family/variations
    [(variation :kb/row "Row" "One-arm" :alternating (sets-of [8] 3 5 60))
     (variation :kb/gorilla-row "Gorilla row" "Gorilla (two bells)" :alternating (sets-of [8] 3 5 60))
     (variation :kb/renegade-row "Renegade row" "Renegade (plank)" :alternating (sets-of [5] 3 5 60))]}
   {:family/id :get-up :family/name "Get-up" :family/kind :grind
    :family/variations
    ;; full get-ups: one per side at the top of each minute, holding the bell
    ;; through the rest of the minute; 3 -> 10 minutes, a minute added every
    ;; light day. Half get-ups: about 15 s each, sets with rest
    [(variation :kb/get-up "Turkish get-up" "Full" :alternating
                (assoc (sets-of [1] 3 10 30) :program/timing emom))
     (variation :kb/half-get-up "Half get-up" "Half (to sitting)" :alternating (sets-of [3] 3 5 30)
                {:exercise/rate-per-min 4})]}])

(def exercises
  "Every variation by id, with its family's kind: what the engine programs."
  (into {} (for [{:family/keys [id kind variations]} families
                 v variations]
             [(:exercise/id v) (assoc v :exercise/kind kind :exercise/family id)])))

(def exercise-order
  "Picker order: families in order, main variation first."
  (vec (for [f families v (:family/variations f)] (:exercise/id v))))

(def family-index (into {} (map (juxt :family/id identity)) families))

(def swing+cp-cycle
  {:cycle/id :swing-cp/kg16-24
   :cycle/week
   [{:day/label "A" :day/weekday :mon :day/slots [:swing-heavy :cp-light]}
    {:day/label "B" :day/weekday :thu :day/slots [:swing-light :cp-heavy]}]
   :cycle/tracks
   {:swing-light {:track/id :swing-light :track/exercise :kb/swing
                  :track/role :light :track/kg 16
                  :track/scheme {:scheme/type :volume :scheme/rungs [10]
                                 :scheme/max-sets 10}
                  :track/timing emom
                  :track/advance {:advance/type :walk
                                  :advance/start {:sets 4 :rungs [10]}
                                  :advance/every 2}}
    :swing-heavy {:track/id :swing-heavy :track/exercise :kb/swing
                  :track/role :heavy :track/kg 24
                  :track/scheme {:scheme/type :volume :scheme/rungs [10]
                                 :scheme/max-sets 10}
                  :track/timing emom
                  :track/advance {:advance/type :below
                                  :advance/track :swing-light}}
    :cp-light    {:track/id :cp-light :track/exercise :kb/clean-press
                  :track/role :light :track/kg 16
                  :track/scheme {:scheme/type :ladder :scheme/start-top 3
                                 :scheme/max-top 5 :scheme/max-ladders 5}
                  :track/timing rest-60
                  :track/advance {:advance/type :walk
                                  :advance/start {:sets 3 :rungs [3 2 1]}
                                  :advance/every 1}}
    :cp-heavy    {:track/id :cp-heavy :track/exercise :kb/clean-press
                  :track/role :heavy :track/kg 24
                  :track/scheme {:scheme/type :ladder :scheme/start-top 3
                                 :scheme/max-top 5 :scheme/max-ladders 5}
                  :track/timing rest-60
                  :track/advance {:advance/type :below
                                  :advance/track :cp-light}}}
   :cycle/on-complete [:heavier :complexity :density]})

(def athlete
  {:athlete/bells-kg [16 24 32]
   :athlete/cycle    swing+cp-cycle
   :athlete/log      []
   :athlete/prefs    {:sound? true :vibrate? true}
   :athlete/history  []})
