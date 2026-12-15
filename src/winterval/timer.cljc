(ns winterval.timer
  "The set timer as pure functions of the timer state and the clock: which
  phase it is in, and which sound to play when the phase changes. app.cljs
  plays the sounds; views.cljs draws the phase.

  Every timed stretch ends with a 5-second count: the lead-in before the
  first set ticks one sound, the end of a work minute or a rest ticks
  another, then the go (or finish) beep marks the change."
  (:require [com.fulcrologic.guardrails.malli.core :refer [>defn =>]]
            [winterval.malli-specs :as ms]))

(def lead-in-s "Countdown before the first set." 5)
(def count-s "Seconds counted out with ticks before any change." 5)

(>defn start
  "A new timer for track `id` at `now`: the first set begins after the
  lead-in."
  [id rx now]
  [:keyword ::ms/rx int? => ::ms/timer]
  {:track id :rx rx :start (+ now (* 1000 lead-in-s)) :done 0
   :mode (get-in rx [:rx/timing :timing/type])})

(>defn phase
  "Where `timer` is at `now`. :left counts whole seconds down to the next
  change, 1 being the last; nil while a set has no clock (fixed-rest work)."
  [{:keys [rx start mode done]} now]
  [::ms/timer int? => ::ms/timer-phase]
  (let [secs  (/ (- now start) 1000)
        sets  (:rx/sets rx)
        until (fn [end] (int (- end (Math/floor secs))))]
    (cond
      (neg? secs)
      {:phase :lead-in :set 0 :left (until 0)}

      (= mode :emom)
      (let [minute (int (Math/floor (/ secs 60)))]
        (if (< minute sets)
          {:phase :work :set minute :left (- 60 (int (Math/floor (mod secs 60))))}
          {:phase :finished :set sets :left nil}))

      (>= done sets)
      {:phase :finished :set sets :left nil}

      (and (pos? done) (< secs (get-in rx [:rx/timing :timing/rest-s])))
      {:phase :rest :set done :left (until (get-in rx [:rx/timing :timing/rest-s]))}

      :else
      {:phase :work :set done :left nil})))

(>defn cue
  "The sound for moving from phase `prev` (nil when the timer just started)
  to `cur`: a tick for each of the last seconds of a countdown (one sound in
  the lead-in, another before a set or rest ends), the go beep when a set
  begins on the clock, the finish beep after the last set. A rest started
  by tapping Finished needs no sound."
  [prev cur]
  [[:maybe ::ms/timer-phase] ::ms/timer-phase => ::ms/cue]
  (let [{:keys [phase left]} cur
        counting? (and left (<= left count-s))]
    (cond
      (= prev cur)                             nil
      (= phase :finished)                      :finish
      (and (= phase :work)
           (or (not= :work (:phase prev))
               (not= (:set prev) (:set cur)))) :go
      counting?                                (if (= phase :lead-in) :lead-tick :end-tick)
      :else                                    nil)))

(def resume-max-ms
  "How long since its last change a saved timer still comes back after the
  app restarts: longer than any rest, shorter than a forgotten one."
  (* 60 60 1000))

(>defn resume
  "A timer saved before the app closed, as it stands at `now`, with its
  phase set so no sound replays; nil when it has finished or its last
  change was over `resume-max-ms` ago."
  [timer now]
  [::ms/timer int? => [:maybe ::ms/timer]]
  (let [ph (phase timer now)]
    (when-not (or (= :finished (:phase ph))
                  (> (- now (:start timer)) resume-max-ms))
      (assoc timer :phase ph))))
