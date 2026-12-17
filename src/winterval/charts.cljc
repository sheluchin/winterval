(ns winterval.charts
  "Pure builders for the calendar and the weekly chart: data in,
  data or hiccup out. Colors are CSS variables (--viz-*) set in css/app.css,
  validated with the dataviz palette script against the dark card surface.

  Chart rules followed: one axis; columns <= 24px with a 4px rounded cap and
  a square baseline; 2px surface gap between stacked segments; hairline
  recessive grid; Done = the accent hue, Planned = de-emphasis gray,
  Forecast = that gray faint with a dashed outline (a guess, not a plan); a
  value label only on the selected week; every value also in the Plan list."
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
   ;; Forecast: the planned gray, faint and outlined, so it reads as a guess
   :forecast "var(--viz-planned)"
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

;; --- How much time the chart shows ----------------------------------------------
;; A range is a window of weeks; ‹ › page it by half its span. Spans over
;; half a year sum weeks into months, so bars stay wide enough to read.

(def range-weeks
  "Weeks each range shows (winterval.vocab/chart-ranges); :all has no span."
  {:3m 13 :6m 26 :1y 52 :2y 104})

(def monthly-over
  "More weeks than this on the chart and it shows months instead."
  26)

(>defn- ym
  "\"2026-11\" for a date in November 2026."
  [date]
  [::ms/date => :string]
  (subs date 0 7))

(>defn by-month
  "Weeks summed per calendar month of their Monday, oldest first. A month's
  :start is its first week's; :done, :planned, :asked and :forecast are the
  weeks' sums (:asked and :forecast only when some week has them), :effort
  the mean of the weeks' ratings, to one decimal."
  [weeks]
  [[:vector ::ms/work-week] => [:vector ::ms/work-week]]
  (into []
        (map (fn [wks]
               (let [sum  (fn [k] (reduce + (keep k wks)))
                     effs (keep :effort wks)]
                 (cond-> {:start (:start (first wks)) :done (sum :done) :planned (sum :planned)}
                   (some :asked wks)    (assoc :asked (sum :asked))
                   (some :forecast wks) (assoc :forecast (sum :forecast))
                   (seq effs)           (assoc :effort (/ (Math/round (* 10.0 (/ (reduce + effs) (count effs)))) 10.0))))))
        (partition-by (comp ym :start) (sort-by :start weeks))))

(>defn window
  "What the chart shows of `weeks` for range `rng`, paged `offset` weeks
  from where it opens: a span with today's week about a quarter in, so
  most of it is ahead. It never starts before the first week or runs past
  the last; data shorter than the span shows whole. Spans over
  `monthly-over` weeks show whole months, summed (`by-month`). :prev and
  :next are the offsets ‹ and › go to, half a span back or on, nil at
  either end. :all shows every week, months when there are many, no paging."
  [weeks today rng offset]
  [[:vector ::ms/work-week] ::ms/date ::ms/chart-range int? => ::ms/chart-window]
  (let [weeks (vec (sort-by :start weeks))
        span  (range-weeks rng)]
    (if (or (nil? span) (empty? weeks))
      (let [monthly? (> (count weeks) monthly-over)]
        {:rows (if monthly? (by-month weeks) weeks) :monthly? monthly? :prev nil :next nil})
      (let [day      e/date->day
            home     (- (e/week-start (day today)) (* 7 (quot span 4)))
            lo       (day (:start (first weeks)))
            hi       (max lo (- (day (:start (peek weeks))) (* 7 (dec span))))
            clamp    #(max lo (min hi %))
            start    (clamp (+ home (* 7 offset)))
            end      (+ start (* 7 (dec span)))
            half     (* 7 (quot span 2))
            off-of   #(quot (- (clamp %) home) 7)
            monthly? (> span monthly-over)
            ;; months whole: a month cut at an edge would read as a short bar
            in?      (if monthly?
                       (let [a (ym (e/day->date start)) b (ym (e/day->date end))]
                         #(let [m (ym (:start %))] (and (<= (compare a m) 0) (<= (compare m b) 0))))
                       #(<= start (day (:start %)) end))
            rows     (filterv in? weeks)]
        {:rows     (if monthly? (by-month rows) rows)
         :monthly? monthly?
         :prev     (when (> start lo) (off-of (- start half)))
         :next     (when (< start hi) (off-of (+ start half)))}))))

(>defn- days-in-month [ym*]
  [:string => pos-int?]
  (- (e/date->day (str (next-month ym*) "-01")) (e/date->day (str ym* "-01"))))

(>defn month-label
  "Axis label under a month's bar, `band` units wide: each month's initial
  when bars are wide, with January as its year (’27); else only every 3rd,
  6th or 12th month that fits 30 units apart, January as \"2027\", nil for
  the rest."
  [date band]
  [::ms/date number? => [:maybe :string]]
  (let [[y m] (date-parts date)
        mon   (month-names (dec m))]
    (if (>= band 18)
      (if (= m 1) (str "’" (subs (str y) 2)) (subs mon 0 1))
      (let [step (cond (>= (* 3 band) 30) 3 (>= (* 6 band) 30) 6 :else 12)]
        (when (zero? (mod (dec m) step))
          (if (= m 1) (str y) (subs mon 0 3)))))))

(>defn work-chart
  "Work (kg moved) over every plan, a column per week, or per month when
  `opts` has :monthly? (rows from `by-month`): stacked Done/Planned, then
  a Forecast column (outlined, faint gray) where rows carry :forecast,
  a step line at what the plan asked (when rows carry :asked), month
  names under the axis, a dashed rule where a new plan took over, and
  today marked; both rules sit on their day within the week or month.
  One chart for every measure: `opts` gives the axis's number format
  (:fmt), the image's description (:aria), and optionally :select, a
  function from a row's start to the actions a tap on its band runs (nil:
  not tappable). The selected week's row, its week or month, is banded.
  No hover, so a pointer passing over doesn't jump around."
  [weeks changes today selected {:keys [fmt aria select monthly?]}]
  [[:vector ::ms/work-week] [:vector ::ms/plan-switch] ::ms/date [:maybe ::ms/date]
   [:map [:fmt fn?] [:aria :string] [:select {:optional true} fn?] [:monthly? {:optional true} :boolean]]
   => vector?]
  (let [;; a row of mean effort ratings under the bars, when any week has one
        eff?   (boolean (some :effort weeks))
        {:keys [w h left right top bottom]}
        (cond-> work-geom eff? (-> (update :h + 32) (update :bottom + 32)))
        n      (max 1 (count weeks))
        top-v  (nice-max (reduce max 0 (map #(max (+ (:done %) (:planned %) (:forecast % 0)) (:asked % 0)) weeks)))
        y      (fn [v] (- h bottom (* (- h top bottom) (/ v top-v))))
        band   (/ (- w left right) n)
        bar-w  (min 24 (max 2 (* band 0.7)))
        base   (- h bottom)
        ;; the row holding a date: its week, or its month
        key-of (fn [date] (if monthly? (ym date) (e/day->date (e/week-start (e/date->day date)))))
        row?   (fn [start date] (and date (= (key-of start) (key-of date))))
        ;; position in rows from the first, `half` a day on into the date's
        ;; day within its week or month
        idx    (fn [date half]
                 (let [d (e/date->day date)
                       [into-row len] (if monthly?
                                        [(dec (nth (date-parts date) 2)) (days-in-month (ym date))]
                                        [(- d (e/week-start d)) 7])]
                   (some->> (keep-indexed (fn [i wk] (when (row? (:start wk) date) i)) weeks)
                            first
                            (+ (/ (+ into-row half) len)))))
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
              pts (keep-indexed (fn [i wk] (when-let [ef (:effort wk)] [i ef (row? (:start wk) selected)])) weeks)]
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
                      (when (row? start selected)
                        [:rect {:replicant/key "sel" :x (x-of i) :y (- top 2) :width band
                                :height (- h top 16) :rx 4 :fill (ink :grid) :fill-opacity 0.7}]))
                    weeks)
      (for [v [0 (/ top-v 2) top-v] :let [yv (y v)]]
        [:g {:replicant/key (str "t" v)}
         [:line {:x1 left :x2 (- w right) :y1 yv :y2 yv :stroke (ink :grid) :stroke-width 1}]
         [:text {:x (- left 5) :y (+ yv 4) :text-anchor "end" :font-size 11
                 :fill (ink :label) :class ["tabular-nums"]} (fmt (long v))]])
      (for [[i {:keys [start done planned forecast]}] (map-indexed vector weeks)
            :let [forecast (or forecast 0)
                  x    (+ (x-of i) (/ (- band bar-w) 2))
                  yd   (y done)
                  yp   (y (+ done planned))
                  yf   (y (+ done planned forecast))
                  gap* (if (and (pos? done) (pos? planned)) (:gap geom) 0)
                  gapf (if (and (pos? (+ done planned)) (pos? forecast)) (:gap geom) 0)
                  [_ m d] (date-parts start)
                  label (if monthly?
                          (month-label start band)
                          (when (or (zero? i) (<= d 7)) (subs (month-names (dec m)) 0 3)))]]
        [:g {:replicant/key start}
         (when (pos? done)
           [:path {:d (column-path x bar-w yd base (zero? (+ planned forecast))) :fill (ink :done)}])
         (when (pos? planned)
           [:path {:d (column-path x bar-w yp (- yd gap*) (zero? forecast)) :fill (ink :planned)}])
         ;; hypothetical: the planned gray, faint, with a dashed outline
         (when (pos? forecast)
           [:path {:d (column-path (+ x 0.5) (- bar-w 1) (+ yf 0.5) (- yp gapf) true)
                   :fill (ink :forecast) :fill-opacity 0.3 :stroke (ink :forecast) :stroke-width 1
                   :stroke-dasharray "2 1.5"}])
         (when label
           [:text (cond-> {:x (x-of i) :y (- h 5) :font-size 11 :fill (ink :label)}
                    (and monthly? (>= band 18)) (assoc :x (+ (x-of i) (/ band 2)) :text-anchor "middle"))
            label])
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
      (for [{:keys [date]} changes :let [i (idx date 0)] :when i]
        (rule (str "c" date) i (ink :strong) "4 3" "New plan" 2))
      (when-let [i (idx today (/ 1 2))]
        [(rule "today" i "var(--viz-today)" nil "Today" 1)])))))
