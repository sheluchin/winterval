(ns winterval.charts-test
  (:require [fulcro-spec.core :refer [specification behavior assertions =>]]
            [winterval.charts :as sut]
            [winterval.engine :as e]
            [winterval.model :as model]))

(def sched (e/schedule model/swing+cp-cycle model/exercises [] "2026-11-16"))
(def s0 (first sched))
(defn with-outcomes [s os] (update s :slots #(mapv (fn [sl o] (assoc sl :outcome o)) % os)))

(specification {:covers {`winterval.charts/fmt-date "54d641,2ca9e2"
                         `winterval.charts/date-parts "dbac0a"}} "fmt-date"
  (assertions
    "gives weekday, day without padding and short month"
    (sut/fmt-date "2026-11-16") => "Mon 16 Nov"
    (sut/fmt-date "2027-01-04") => "Mon 4 Jan"))

(specification {:covers {`winterval.charts/month-title "18e01c,3875ef"}} "month-title"
  (assertions
    "names the month and year"
    (sut/month-title "2026-11") => "November 2026"
    (sut/month-title "2027-01") => "January 2027"))

(specification {:covers {`winterval.charts/months "6be544,9e413f"
                         `winterval.charts/next-month "d5d08f"}} "months"
  (assertions
    "lists every month from the first date's through the last date's"
    (sut/months "2026-11-16" "2027-01-04") => ["2026-11" "2026-12" "2027-01"]
    "is one month when both dates share it"
    (sut/months "2026-11-01" "2026-11-30") => ["2026-11"]
    "is empty when the end comes first"
    (sut/months "2026-12-01" "2026-11-30") => []))

(specification {:covers {`winterval.charts/month-weeks "9d4e97,cd665e"}} "month-weeks"
  (let [nov (sut/month-weeks "2026-11")]
    (assertions
      "starts weeks on Monday, blank before the 1st (1 Nov 2026 is a Sunday)"
      (first nov) => [nil nil nil nil nil nil "2026-11-01"]
      "pads the last week with blanks"
      (peek nov) => ["2026-11-30" nil nil nil nil nil nil]
      "holds every day of the month once"
      (count (remove nil? (apply concat nov))) => 30
      "fits a February starting on Monday in four weeks"
      (count (sut/month-weeks "2027-02")) => 4)))

(specification {:covers {`winterval.charts/session-status "9039da"}} "session-status"
  (assertions
    "is :planned when nothing is logged"
    (sut/session-status s0) => :planned
    "is :open when some lifts are logged"
    (sut/session-status (assoc (with-outcomes s0 [:done nil]) :projected? false)) => :open
    "is :partial once all are logged and any fell short, else :done"
    (sut/session-status (assoc (with-outcomes s0 [:done :done]) :projected? false)) => :done
    (sut/session-status (assoc (with-outcomes s0 [:partial :done]) :projected? false)) => :partial
    (sut/session-status (assoc (with-outcomes s0 [:done :partial]) :projected? false)) => :partial))

(specification {:covers {`winterval.charts/nice-max "73c457"}} "nice-max"
  (assertions
    "is 10 for an empty chart"
    (sut/nice-max 0) => 10
    "rounds up to 1, 2 or 5 times a power of ten"
    (map sut/nice-max [7 22 48 60 160 999]) => [10 50 50 100 200 1000]
    "keeps an exact round value"
    (sut/nice-max 200) => 200))

(defn- nodes [hiccup tag]
  (filter #(and (vector? %) (= tag (first %))) (tree-seq coll? seq hiccup)))

(specification {:covers {`winterval.charts/fmt-tonnes "9ad676"}} "fmt-tonnes"
  (assertions
    "shows kg under a tonne as they are"
    (mapv sut/fmt-tonnes [0 800]) => ["0" "800"]
    "shows tonnes with one decimal under 10, dropping a .0"
    (mapv sut/fmt-tonnes [2440 2000]) => ["2.4t" "2t"]
    "shows whole tonnes from 10"
    (sut/fmt-tonnes 12400) => "12t"))

(specification {:covers {`winterval.charts/plan-strip "35525e,8cc437"}} "plan-strip"
  (let [wks   [{:week 1 :asked 100 :done 100} {:week 2 :asked 200 :done 50} {:week 3 :asked 400 :done 0}]
        svg   (sut/plan-strip wks 2 "Week 2 of 3")
        fills (fn [k] (map (comp :replicant/key second) (filter #(= k (:fill (second %))) (nodes svg :path))))
        top   (fn [k] (some #(when (= k (:replicant/key (second %))) (:d (second %))) (nodes svg :path)))]
    (assertions
      "is two text lines tall, so it fits beside Train's heading"
      ((juxt :width :height) (second svg)) => [112 40]
      "describes itself for screen readers"
      ((juxt :role :aria-label) (second svg)) => ["img" "Week 2 of 3"]
      "draws every week's ask in gray"
      (fills "var(--viz-planned)") => ["a1" "a2" "a3"]
      "draws done work over it in the Done hue, skipping weeks with nothing done"
      (fills "var(--viz-done)") => ["d1" "d2"]
      "scales columns to the biggest week: the largest ask reaches the top"
      (boolean (re-find #",2(\.0)? " (top "a3"))) => true
      "marks only the week Train is on, under its column"
      (mapv (comp (juxt :replicant/key :y) second) (nodes svg :rect)) => [["now" 37]])))

(specification {:covers {`winterval.charts/work-chart "67a1d3,d8c6e9"
                         `winterval.charts/column-path "726384,310fde"}} "work-chart"
  (let [weeks   [{:start "2026-11-16" :done 1000 :planned 0}
                 {:start "2026-11-23" :done 500 :planned 500}
                 {:start "2026-11-30" :done 0 :planned 2000}]
        changes [{:date "2026-11-20" :lifts ["Snatch" "Goblet squat"]}]
        kg      {:fmt sut/fmt-tonnes :aria "kg per week" :select (fn [s] [[:week/select s]])}
        svg     (sut/work-chart weeks changes "2026-11-24" "2026-11-23" kg)
        txt     (map last (nodes svg :text))
        lines   (nodes svg :line)]
    (assertions
      "is an accessible image, described as asked"
      (select-keys (second svg) [:role :aria-label]) => {:role "img" :aria-label "kg per week"}
      "formats the axis as asked: minutes or reps as plain numbers"
      (every? (set (map last (nodes (sut/work-chart weeks changes "2026-11-24" nil {:fmt str :aria "min"}) :text)))
              ["0" "1000" "2000"]) => true
      "a week's tap runs the actions :select gives, never on hover; nil from it makes that week inert"
      (let [svg2 (sut/work-chart weeks changes "2026-11-24" nil
                                 {:fmt str :aria "a" :select #(when (= % "2026-11-23") [[:week/select %]])})
            ons  (map #(:on (second %)) (filter #(= "transparent" (:fill (second %))) (nodes svg2 :rect)))]
        (filter some? ons)) => [{:click [[:week/select "2026-11-23"]]}]
      "draws the plan as a step line, level across each week at what it asked, only when weeks carry it"
      (let [plan  (fn [asks] (some (fn [p] (when (= "plan" (:replicant/key (second p))) (:d (second p))))
                                   (nodes (sut/work-chart (mapv #(assoc %1 :asked %2) weeks asks) changes
                                                          "2026-11-24" nil {:fmt str :aria "a"})
                                          :path)))
            ys    (fn [d] (map second (re-seq #",([\d.]+)" d)))
            flat  (plan [1000 1000 1000])]
        [(re-find #"^M32," flat) (re-find #"L314,[\d.]+$" flat) (count (set (ys flat)))
         (count (set (ys (plan [1000 0 2000])))) (some #(= "plan" (:replicant/key (second %))) (nodes svg :path))])
      => ["M32," "L314,95" 1 3 nil]
      "rounds only the top segment: Done under Planned stays square"
      (map #(boolean (re-find #"Q" (:d (second %)))) (nodes svg :path)) => [true false true true]
      "draws Done and Planned segments where they exist"
      (count (nodes svg :path)) => 4
      "ticks the axis at 0, half and the rounded top, in tonnes"
      (every? (set txt) ["0" "1t" "2t"]) => true
      "names the month under its first week"
      (filter #{"Nov"} txt) => ["Nov"]
      "marks the new plan in the week it took over, with a dashed rule"
      [(contains? (set txt) "New plan") (some #(get-in % [1 :stroke-dasharray]) lines)] => [true "4 3"]
      "places the new-plan rule on its day: Fri 20 Nov is 4/7 into the first week"
      (some #(when (get-in % [1 :stroke-dasharray]) (double (get-in % [1 :x1]))) lines)
      => (double (+ 32 (* (/ (- 320 32 6) 3) 4/7)))
      "marks today"
      (contains? (set txt) "Today") => true
      "outlines the selected week, and every week's tap runs what :select gives it"
      (keep #(get-in (second %) [:on :click]) (nodes svg :rect))
      => [[[:week/select "2026-11-16"]] [[:week/select "2026-11-23"]] [[:week/select "2026-11-30"]]]
      "leaves out marks for dates outside the chart"
      (count (nodes (sut/work-chart weeks [{:date "2027-03-01" :lifts []}] "2027-03-01" nil kg) :line)) => 3)))
