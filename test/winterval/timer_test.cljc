(ns winterval.timer-test
  (:require [fulcro-spec.core :refer [specification assertions =>]]
            [winterval.engine :as e]
            [winterval.model :as model]
            [winterval.timer :as sut]))

;; Week 1 Day A: swing heavy is EMOM 2 × 10; clean & press light is 3 ladders
;; of (3-2-1) with 60 s rest
(def slots (:slots (e/today model/swing+cp-cycle model/exercises [])))
(def emom (:rx (first slots)))
(def fixed (:rx (second slots)))

(defn s->ms [s] (long (* 1000 s)))

(defn cues
  "Run a 250 ms fake clock from 0 to `until-s`; `taps` maps a second to the
  sets finished by tapping then. Returns [second cue] for every sound."
  [rx until-s taps]
  (loop [ms 0, prev nil, t (sut/start :x rx 0), out []]
    (if (> ms (s->ms until-s))
      out
      (let [t  (if-let [n (get taps (/ ms 1000))] (assoc t :done n :start ms) t)
            ph (sut/phase t ms)
            c  (sut/cue prev ph)]
        (recur (+ ms 250) ph t (cond-> out c (conj [(/ ms 1000) c])))))))

(specification {:covers {`winterval.timer/start "d536c1,bbb2dc"}} "start"
  (let [t (sut/start :swing-heavy emom 1000)]
    (assertions
      "starts the first set after the 5-second lead-in"
      (:start t) => 6000
      "takes its mode from the prescription and has no sets done"
      ((juxt :mode :done :track) t) => [:emom 0 :swing-heavy])))

(specification {:covers {`winterval.timer/phase "61f020,34136a"}} "phase"
  (let [et (sut/start :x emom 0)
        ft (sut/start :x fixed 0)]
    (assertions
      "counts the lead-in down from 5 to 1"
      (sut/phase et 0) => {:phase :lead-in :set 0 :left 5}
      (sut/phase et 4999) => {:phase :lead-in :set 0 :left 1}
      "an EMOM set counts its minute down from 60"
      (sut/phase et 5000) => {:phase :work :set 0 :left 60}
      (sut/phase et 64999) => {:phase :work :set 0 :left 1}
      "the next minute is the next set"
      (sut/phase et 65000) => {:phase :work :set 1 :left 60}
      "EMOM is finished after its last minute"
      (sut/phase et 125000) => {:phase :finished :set 2 :left nil}
      "a fixed-rest set has no clock until it's tapped finished"
      (sut/phase ft 50000) => {:phase :work :set 0 :left nil}
      "a tap starts the rest, counted down"
      (sut/phase (assoc ft :done 1 :start 50000) 50000) => {:phase :rest :set 1 :left 60}
      (sut/phase (assoc ft :done 1 :start 50000) 109999) => {:phase :rest :set 1 :left 1}
      "after the rest comes the next set"
      (sut/phase (assoc ft :done 1 :start 50000) 110000) => {:phase :work :set 1 :left nil}
      "fixed-rest is finished when every set is tapped"
      (sut/phase (assoc ft :done 3 :start 50000) 50000) => {:phase :finished :set 3 :left nil})))

(specification {:covers {`winterval.timer/cue "ca2471,b19b8a"}} "cue"
  (let [ec (cues emom 130 {})
        fc (cues fixed 205 {20 1, 100 2, 200 3})]
    (assertions
      "the lead-in ticks 5 times, one a second, then go"
      (take 6 ec) => [[0 :lead-tick] [1 :lead-tick] [2 :lead-tick] [3 :lead-tick] [4 :lead-tick] [5 :go]]
      "each EMOM minute ends with 5 different ticks, then go for the next set"
      (subvec ec 6 12) => [[60 :end-tick] [61 :end-tick] [62 :end-tick] [63 :end-tick] [64 :end-tick] [65 :go]]
      "the last minute ends with the ticks, then the finish beep"
      (subvec ec 12) => [[120 :end-tick] [121 :end-tick] [122 :end-tick] [123 :end-tick] [124 :end-tick] [125 :finish]]
      "no sound while a fixed-rest set runs, nor for the tap that starts a rest"
      (subvec fc 5 7) => [[5 :go] [75 :end-tick]]
      "a rest ends with the ticks, then go"
      (subvec fc 7 12) => [[76 :end-tick] [77 :end-tick] [78 :end-tick] [79 :end-tick] [80 :go]]
      "the last tap gives the finish beep"
      (last fc) => [200 :finish]
      "nothing repeats while the phase stays the same"
      (sut/cue {:phase :work :set 0 :left 30} {:phase :work :set 0 :left 30}) => nil
      "nothing sounds outside the last 5 seconds"
      (sut/cue {:phase :work :set 0 :left 30} {:phase :work :set 0 :left 29}) => nil)))

(specification {:covers {`winterval.timer/resume "868347,ea9593"}} "resume"
  (let [t (sut/start :x emom 0)]
    (assertions
      "comes back mid-timer with the phase it is in now, so no sound replays"
      (:phase (sut/resume t (s->ms 70))) => (sut/phase t (s->ms 70))
      "keeps the saved timer otherwise"
      (dissoc (sut/resume t (s->ms 70)) :phase) => t
      "is gone once the timer has finished"
      (sut/resume t (s->ms 200)) => nil
      "is gone after an hour without a change, even mid-set"
      (sut/resume (sut/start :x fixed 0) (+ (s->ms 5) sut/resume-max-ms 1)) => nil
      "a set with no clock still comes back within the hour"
      (:phase (:phase (sut/resume (sut/start :x fixed 0) (s->ms 600)))) => :work)))
