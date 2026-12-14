(ns winterval.charts
  "Pure builders for the calendar and the weekly chart: data in,
  data or hiccup out. Colors are CSS variables (--viz-*) set in css/app.css,
  validated with the dataviz palette script against the dark card surface.

  Chart rules followed: one axis; columns <= 24px with a 4px rounded cap and
  a square baseline; 2px surface gap between stacked segments; hairline
  recessive grid; Done = the accent hue, Planned = de-emphasis gray; a value
  label only on the selected week; every value also in the Plan list."
  (:require [clojure.string :as str]
            [com.fulcrologic.guardrails.malli.core :refer [>defn >defn- =>]]
            [winterval.engine :as e]
            [winterval.malli-specs :as ms]))

;; --- Dates for people ---------------------------------------------------------

(def month-names ["January" "February" "March" "April" "May" "June" "July"
                  "August" "September" "October" "November" "December"])

(def weekday-short {:mon "Mon" :tue "Tue" :wed "Wed" :thu "Thu" :fri "Fri" :sat "Sat" :sun "Sun"})

(>defn- date-parts [date]
  [::ms/date => [:tuple :int :int :int]]
  (mapv parse-long (str/split date #"-")))

(>defn fmt-date
  "\"Mon 16 Nov\"."
  [date]
  [::ms/date => :string]
  (let [[_ m d] (date-parts date)]
    (str (weekday-short (e/weekday (e/date->day date))) " " d " " (subs (month-names (dec m)) 0 3))))

(>defn month-title
  "\"November 2026\" for a YYYY-MM month."
  [ym]
  [:string => :string]
  (let [[y m] (map parse-long (str/split ym #"-"))]
    (str (month-names (dec m)) " " y)))

;; --- Calendar ------------------------------------------------------------------

(>defn- next-month [ym]
  [:string => :string]
  (let [[y m] (map parse-long (str/split ym #"-"))]
    (if (= m 12)
      (str (inc y) "-01")
      (str y "-" (when (< (inc m) 10) "0") (inc m)))))

(>defn months
  "YYYY-MM months from the month of `from` through the month of `to`."
  [from to]
  [::ms/date ::ms/date => [:vector :string]]
  (let [end (subs to 0 7)]
    (loop [ym (subs from 0 7), acc []]
      (if (pos? (compare ym end)) acc (recur (next-month ym) (conj acc ym))))))

(>defn month-weeks
  "Monday-first weeks of month `ym`: 7 cells each, a date or nil."
  [ym]
  [:string => [:vector [:vector [:maybe ::ms/date]]]]
  (let [start (e/date->day (str ym "-01"))
        n     (- (e/date->day (str (next-month ym) "-01")) start)
        lead  (count (take-while #(not= % (e/weekday start)) e/weekday-order))
        cells (concat (repeat lead nil) (map #(e/day->date (+ start %)) (range n)))]
    (mapv vec (partition 7 7 (repeat nil) cells))))

(>defn session-status
  "One word for a whole session: :planned (nothing logged), :open (some lifts
  logged), else :partial if any lift fell short, or :done."
  [s]
  [::ms/session => [:enum :planned :open :partial :done]]
  (let [os (set (map :outcome (:slots s)))]
    (cond (:projected? s) :planned
          (contains? os nil)        :open
          (os :partial)   :partial
          :else           :done)))

;; --- Shared chart geometry and ink ----------------------------------------------

(def geom
  "viewBox units; the SVG scales to the card width."
  {:w 320 :h 150 :left 30 :right 6 :top 20 :bottom 22 :bar-max 24 :gap 2 :r 4})

(def ink
  {:done    "var(--viz-done)"
   :planned "var(--viz-planned)"
   :grid    "var(--viz-grid)"
   :label   "var(--viz-label)"
   :strong  "var(--viz-strong)"})

(>defn nice-max
  "Smallest of 1/2/5 x 10^k at or above `n`, so the half-way tick is round too."
  [n]
  [nat-int? => pos-int?]
  (if (<= n 0)
    10
    (let [mag (loop [m 1] (if (> (* m 10) n) m (recur (* m 10))))]
      (long (some #(when (>= (* % mag) n) (* % mag)) [1 2 5 10])))))

(>defn- column-path
  "Rect from y0 down to y1; top corners rounded by r when `cap?`."
  [x w y0 y1 cap?]
  [number? number? number? number? :boolean => :string]
  (let [r (if cap? (min (:r geom) (/ w 2) (- y1 y0)) 0)]
    (str "M" x "," y1 " V" (+ y0 r)
         (when (pos? r) (str " Q" x "," y0 " " (+ x r) "," y0))
         " H" (- (+ x w) r)
         (when (pos? r) (str " Q" (+ x w) "," y0 " " (+ x w) "," (+ y0 r)))
         " V" y1 " Z")))

;; --- The plan at a glance, for Train's header (SVG) -----------------------------

(def strip-geom
  "Two text lines tall, so it sits beside Train's heading without adding height."
  {:w 112 :h 40 :base 34})

(>defn plan-strip
  "The whole plan in a thumbnail: one column per plan week, as tall as the
  kg it asks for, Done hue as far as it's done, gray for the rest; a tick
  in today's amber under the week Train is on. No axis or labels: Stats
  has the detail. `aria` describes it."
  [weeks current aria]
  [[:vector ::ms/week-work] pos-int? :string => vector?]
  (let [{:keys [w h base]} strip-geom
        n     (max 1 (count weeks))
        top-v (max 1 (reduce max 0 (mapcat (juxt :asked :done) weeks)))
        y     (fn [v] (- base (* (- base 2) (/ (min v top-v) top-v))))
        band  (/ w n)
        bar-w (min 10 (* band 0.7))]
    (into [:svg {:viewBox (str "0 0 " w " " h) :width w :height h :role "img" :aria-label aria}]
          (mapcat
           (fn [i {:keys [week asked done]}]
             (let [x (+ (* band i) (/ (- band bar-w) 2))]
               (cond-> []
                 (pos? asked) (conj [:path {:replicant/key (str "a" week) :fill (:planned ink)
                                            :d (column-path x bar-w (y asked) base true)}])
                 (pos? done)  (conj [:path {:replicant/key (str "d" week) :fill (:done ink)
                                            :d (column-path x bar-w (y done) base true)}])
                 (= week current) (conj [:rect {:replicant/key "now" :x x :y (+ base 3) :width bar-w
                                                :height 3 :rx 1.5 :fill "var(--viz-today)"}]))))
           (range) weeks))))

;; --- Work over time, across plans (SVG) ----------------------------------------
;; One axis: kg moved per calendar week. Done = accent hue, Planned = gray,
;; as in the reps chart. Plan changes are dashed rules in the strong ink with
;; a "New plan" tag; today is a rule in the same amber the calendar uses.

(def work-geom
  {:w 320 :h 176 :left 32 :right 6 :top 34 :bottom 20})

(>defn fmt-tonnes
  "Axis label for kg moved: \"0\", \"800\", \"2.5t\", \"12t\"."
  [kg]
  [nat-int? => :string]
  (cond (< kg 1000)  (str kg)
        (< kg 10000) (let [t (/ (Math/round (/ kg 100.0)) 10.0)]
                       (str (if (== t (Math/floor t)) (long t) t) "t"))
        :else        (str (Math/round (/ kg 1000.0)) "t")))

(>defn work-chart
  "Weekly work (kg moved) over every plan: a stacked Done/Planned column per
  week, a step line at what the plan asked (when weeks carry :asked),
  month initials under the first week of each month, a dashed rule
  where a new plan took over, and today's week marked. One chart for
  every weekly measure: `opts` gives the axis's number format (:fmt), the
  image's description (:aria), and optionally :select, a function from a
  week's start to the actions a tap on its band runs (nil: not tappable).
  No hover, so a pointer passing over doesn't jump around."
  [weeks changes today selected {:keys [fmt aria select]}]
  [[:vector ::ms/work-week] [:vector ::ms/plan-switch] ::ms/date [:maybe ::ms/date]
   [:map [:fmt fn?] [:aria :string] [:select {:optional true} fn?]] => vector?]
  (let [;; a row of mean effort ratings under the bars, when any week has one
        eff?   (boolean (some :effort weeks))
        {:keys [w h left right top bottom]}
        (cond-> work-geom eff? (-> (update :h + 32) (update :bottom + 32)))
        n      (max 1 (count weeks))
        top-v  (nice-max (reduce max 0 (map #(max (+ (:done %) (:planned %)) (:asked % 0)) weeks)))
        y      (fn [v] (- h bottom (* (- h top bottom) (/ v top-v))))
        band   (/ (- w left right) n)
        bar-w  (min 24 (max 2 (* band 0.7)))
        base   (- h bottom)
        ;; position in weeks from the first, including the day within its week
        idx    (fn [date] (let [d (e/date->day date)
                                s (e/day->date (e/week-start d))]
                            (some->> (keep-indexed (fn [i wk] (when (= s (:start wk)) i)) weeks)
                                     first
                                     (+ (/ (- d (e/week-start d)) 7)))))
        x-of   (fn [i] (+ left (* band i)))
        rule   (fn [k i stroke dash label row]
                 (let [x (x-of i) end? (> x (* 0.7 w))]
                   [:g {:replicant/key k}
                    [:line {:x1 x :x2 x :y1 (- top 4) :y2 base :stroke stroke :stroke-width 1.5
                            :stroke-dasharray dash}]
                    [:text {:x (if end? (- x 3) (+ x 3)) :y (- top (if (= row 1) 22 8))
                            :text-anchor (if end? "end" "start") :font-size 11 :font-weight 600
                            :fill stroke} label]]))]
    (into
     [:svg {:viewBox (str "0 0 " w " " h) :class ["w-full" "h-auto" "select-none"]
            :role "img" :aria-label aria}]
     (concat
      ;; effort: its own strip under the bars, a fixed 1-10 scale, a faint
      ;; line joining weeks next to each other that both have ratings
      (when eff?
        (let [ey  (fn [v] (- (+ base 30) (* 16 (/ (- v 1) 9))))
              ex  (fn [i] (+ (x-of i) (/ band 2)))
              pts (keep-indexed (fn [i wk] (when-let [ef (:effort wk)] [i ef (= (:start wk) selected)])) weeks)]
          (concat
           [[:text {:replicant/key "effort" :x (- left 3) :y (+ base 24) :text-anchor "end"
                    :font-size 9 :fill (ink :label)} "Effort"]]
           (for [[[i a] [j b]] (partition 2 1 pts) :when (= j (inc i))]
             [:line {:replicant/key (str "el" i) :x1 (ex i) :y1 (ey a) :x2 (ex j) :y2 (ey b)
                     :stroke (ink :label) :stroke-width 1.5 :stroke-opacity 0.6}])
           (for [[i ef sel?] pts]
             [:g {:replicant/key (str "ep" i)}
              [:circle {:cx (ex i) :cy (ey ef) :r (if sel? 3.5 2.5) :fill (ink (if sel? :strong :label))}]
              ;; every value when there's room, else the picked week's only
              (when (or sel? (>= band 20))
                [:text {:x (ex i) :y (- (ey ef) 5) :text-anchor "middle" :font-size 9
                        :font-weight (if sel? 700 400) :fill (ink (if sel? :strong :label))
                        :class ["tabular-nums"]}
                 (str ef)])]))))
      ;; the picked week: a soft band behind everything, down through the
      ;; effort strip, rather than an outline over the bars
      (keep-indexed (fn [i {:keys [start]}]
                      (when (= start selected)
                        [:rect {:replicant/key "sel" :x (x-of i) :y (- top 2) :width band
                                :height (- h top 16) :rx 4 :fill (ink :grid) :fill-opacity 0.7}]))
                    weeks)
      (for [v [0 (/ top-v 2) top-v] :let [yv (y v)]]
        [:g {:replicant/key (str "t" v)}
         [:line {:x1 left :x2 (- w right) :y1 yv :y2 yv :stroke (ink :grid) :stroke-width 1}]
         [:text {:x (- left 5) :y (+ yv 4) :text-anchor "end" :font-size 11
                 :fill (ink :label) :class ["tabular-nums"]} (fmt (long v))]])
      (for [[i {:keys [start done planned]}] (map-indexed vector weeks)
            :let [x    (+ (x-of i) (/ (- band bar-w) 2))
                  sel? (= start selected)
                  yd   (y done)
                  yp   (y (+ done planned))
                  gap* (if (and (pos? done) (pos? planned)) (:gap geom) 0)
                  [_ m d] (date-parts start)
                  first-of-month? (or (zero? i) (<= d 7))]]
        [:g {:replicant/key start}
         (when (pos? done)
           [:path {:d (column-path x bar-w yd base (zero? planned)) :fill (ink :done)}])
         (when (pos? planned)
           [:path {:d (column-path x bar-w yp (- yd gap*) true) :fill (ink :planned)}])
         (when first-of-month?
           [:text {:x (x-of i) :y (- h 5) :font-size 11 :fill (ink :label)}
            (subs (month-names (dec m)) 0 3)])
         (let [acts (when select (select start))]
           [:rect (cond-> {:x (x-of i) :y 0 :width band :height h :fill "transparent"}
                    acts (assoc :class ["cursor-pointer"] :on {:click acts}))])])
      ;; the plan: a step at what it asked each week, over the bars
      (when (some :asked weeks)
        [[:path {:replicant/key "plan" :fill "none" :stroke (ink :strong) :stroke-width 1.5
                 :stroke-linejoin "round" :class ["pointer-events-none"]
                 :d (str/join " " (map-indexed (fn [i {:keys [asked]}]
                                                 (let [ya (y (or asked 0))]
                                                   (str (if (zero? i) "M" "L") (x-of i) "," ya
                                                        " L" (x-of (inc i)) "," ya)))
                                               weeks))}]])
      (for [{:keys [date]} changes :let [i (idx date)] :when i]
        (rule (str "c" date) i (ink :strong) "4 3" "New plan" 2))
      (when-let [i (idx today)]
        [(rule "today" (+ i (/ 1 14)) "var(--viz-today)" nil "Today" 1)])))))
