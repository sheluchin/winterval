(ns winterval.charts
  "Pure builders for the calendar and the weekly-reps columns: data in,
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

;; --- Weekly reps columns (SVG) -------------------------------------------------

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

(>defn- y-of [v top-v]
  [number? pos-int? => number?]
  (let [{:keys [h top bottom]} geom]
    (- h bottom (* (- h top bottom) (/ v top-v)))))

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

(>defn columns
  "Stacked Done/Planned column per week. `selected` week gets its total over
  the cap; each column band is a hit target that emits [:chart/select week]."
  [rows selected label]
  [[:vector ::ms/week-reps] [:maybe pos-int?] :string => vector?]
  (let [{:keys [w h left right top bottom bar-max gap]} geom
        top-v  (nice-max (reduce max 0 (map #(+ (:done %) (:planned %)) rows)))
        band   (/ (- w left right) (max 1 (count rows)))
        bar-w  (min bar-max (* band 0.6))
        base   (- h bottom)]
    (into
     [:svg {:viewBox (str "0 0 " w " " h) :class ["w-full" "h-auto" "select-none"]
            :role "img" :aria-label label}]
     (concat
      ;; grid + y ticks: 0, half, top
      (for [v [0 (/ top-v 2) top-v] :let [y (y-of v top-v)]]
        [:g {:replicant/key (str "t" v)}
         [:line {:x1 left :x2 (- w right) :y1 y :y2 y :stroke (ink :grid) :stroke-width 1}]
         [:text {:x (- left 6) :y (+ y 4) :text-anchor "end" :font-size 11
                 :fill (ink :label) :class ["tabular-nums"]} (str (long v))]])
      (for [[i {:keys [week done planned]}] (map-indexed vector rows)
            :let [cx  (+ left (* band (+ i 0.5)))
                  x   (- cx (/ bar-w 2))
                  sel? (= week selected)
                  yd  (y-of done top-v)
                  yp  (y-of (+ done planned) top-v)
                  gap* (if (and (pos? done) (pos? planned)) gap 0)]]
        [:g {:replicant/key (str "w" week)}
         (when (pos? done)
           [:path {:d (column-path x bar-w yd base (zero? planned)) :fill (ink :done)}])
         (when (pos? planned)
           [:path {:d (column-path x bar-w yp (- yd gap*) true) :fill (ink :planned)}])
         (when sel?
           [:text {:x cx :y (- yp 6) :text-anchor "middle" :font-size 11 :font-weight 600
                   :fill (ink :strong) :class ["tabular-nums"]} (str (+ done planned))])
         [:text {:x cx :y (- h 6) :text-anchor "middle" :font-size 11
                 :font-weight (if sel? 600 400) :fill (ink (if sel? :strong :label))}
          (str "W" week)]
         ;; hit target: the whole band, taller than the mark
         [:rect {:x (- cx (/ band 2)) :y 0 :width band :height h :fill "transparent"
                 :class ["cursor-pointer"]
                 :on {:click [[:chart/select week]] :pointerenter [[:chart/select week]]}}]])))))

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
  week, month initials under the first week of each month, a dashed rule
  where a new plan took over, and today's week marked. Each week band is a
  hit target that emits [:work/select start]."
  [weeks changes today selected]
  [[:vector ::ms/work-week] [:vector ::ms/plan-switch] ::ms/date [:maybe ::ms/date] => vector?]
  (let [{:keys [w h left right top bottom]} work-geom
        n      (max 1 (count weeks))
        top-v  (nice-max (reduce max 0 (map #(+ (:done %) (:planned %)) weeks)))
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
            :role "img" :aria-label "Work per week in kg, done and planned, across every plan"}]
     (concat
      (for [v [0 (/ top-v 2) top-v] :let [yv (y v)]]
        [:g {:replicant/key (str "t" v)}
         [:line {:x1 left :x2 (- w right) :y1 yv :y2 yv :stroke (ink :grid) :stroke-width 1}]
         [:text {:x (- left 5) :y (+ yv 4) :text-anchor "end" :font-size 11
                 :fill (ink :label) :class ["tabular-nums"]} (fmt-tonnes (long v))]])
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
         (when sel?
           [:rect {:x (x-of i) :y (- top 2) :width band :height (- base top -2) :rx 3
                   :fill "none" :stroke (ink :strong) :stroke-width 1}])
         (when first-of-month?
           [:text {:x (x-of i) :y (- h 5) :font-size 11 :fill (ink :label)}
            (subs (month-names (dec m)) 0 3)])
         [:rect {:x (x-of i) :y 0 :width band :height h :fill "transparent" :class ["cursor-pointer"]
                 :on {:click [[:work/select start]] :pointerenter [[:work/select start]]}}]])
      (for [{:keys [date]} changes :let [i (idx date)] :when i]
        (rule (str "c" date) i (ink :strong) "4 3" "New plan" 2))
      (when-let [i (idx today)]
        [(rule "today" (+ i (/ 1 14)) "var(--ring)" nil "Today" 1)])))))
