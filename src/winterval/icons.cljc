(ns winterval.icons
  "Line icons for the lift families: a stick figure with the bell in the
  lift's key position (the end of a swing, the rack, overhead, the bottom of
  a squat). Every variation of a family shares its icon. Drawn in
  currentColor at a 24-unit viewBox, so they take the text's colour in
  both themes; the caller sizes and dims them."
  (:require [com.fulcrologic.guardrails.malli.core :refer [>defn >defn- =>]]))

(>defn- n
  "A coordinate, to two decimals, without a trailing .0."
  [x]
  [number? => :string]
  (let [r (/ (Math/round (* 100.0 x)) 100.0)]
    (if (== r (Math/floor r)) (str (long r)) (str r))))

(>defn- kb
  "A kettlebell centred at cx,cy: round body, and a handle with a flat top."
  [cx cy s]
  [number? number? number? => vector?]
  (let [w (* 2.1 s) top (- cy (* 4.9 s)) c (* 0.9 s) neck (* 1.5 s) ny (- cy (* 1.9 s))]
    [:g
     [:circle {:cx (n cx) :cy (n cy) :r (n (* 2.4 s))}]
     [:path {:d (str "M" (n (- cx neck)) " " (n ny) " L" (n (- cx w)) " " (n (+ top c))
                     " Q" (n (- cx w)) " " (n top) " " (n (+ (- cx w) c)) " " (n top)
                     " H" (n (- (+ cx w) c))
                     " Q" (n (+ cx w)) " " (n top) " " (n (+ cx w)) " " (n (+ top c))
                     " L" (n (+ cx neck)) " " (n ny))}]]))

(defn- head [x y] [:circle {:cx x :cy y :r 1.9}])
(defn- line [d] [:path {:d d}])
(defn- faint [d] [:path {:d d :opacity ".55"}])
(defn- arc [d] [:path {:d d :stroke-dasharray "1.2 1.9" :opacity ".55"}])
(def ^:private floor [:path {:d "M3 22.5 H21" :opacity ".45"}])

(def shapes
  "Family -> the SVG children of its icon."
  {:swing    [(head 7 4) (line "M7 6 L8 13.5 L6 22 M8 13.5 L10.5 22 M7.4 8 L15.5 10.5")
              (kb 17.6 12.4 1) (arc "M9.5 19 Q15 19.5 17.5 16")]
   :clean    [(head 8 4) (line "M8 6 V14 L6 22 M8 14 L10 22 M8 8 L11.5 11.5 L11 8.5")
              (kb 13.6 11.2 1) (arc "M12 21 Q15 18 14.6 14.5")]
   :snatch   [(head 8 6.5) (line "M8 8.5 V15 L6 22 M8 15 L10 22 M8.4 9.5 L12.5 3")
              (kb 15 4.4 1) (arc "M10.5 21 Q19 18 17.5 8")]
   :press    [(head 8 6.5) (line "M8 8.5 V15 L6 22 M8 15 L10 22 M8.6 9.5 L9.6 3.2")
              (kb 12 4.2 1) (faint "M16 15 V8.5 M14.2 10.3 L16 8.5 L17.8 10.3")]
   :squat    [(head 9 4.5) (line "M9 6.5 L8.5 13.5 L14 14.5 L13.5 21.5 M9 8.5 L11.4 10")
              (kb 13.4 10.6 0.9) floor]
   :deadlift [(head 16 6.5) (line "M14.4 7.8 L7.5 12 L9.5 16.5 L8.5 22 M13.2 8.8 L12.8 15")
              (kb 12.8 18.4 1) floor]
   :row      [(head 16.5 6.5) (line "M14.9 7.8 L7.5 11 L9.5 16 L8.5 22 M13.5 8.8 L12.6 12.4")
              (kb 12.4 15 1) (faint "M17 18.5 V13 M15.4 14.6 L17 13 L18.6 14.6") floor]
   :get-up   [(head 9 6.5) (line "M9.4 8.6 L10 15 L14 21.5 H18 M10 15 L5.5 16 L5.5 22 M9.8 10 L12.8 3.6")
              (kb 14.6 3.4 0.9) floor]})

(>defn lift-icon
  "The icon of lift family `family` as an SVG, hidden from screen readers
  (the lift's name is next to it); nil for a family without one. `attrs`
  are merged onto the <svg>, for its size and classes."
  [family attrs]
  [:keyword map? => [:maybe vector?]]
  (when-let [kids (shapes family)]
    (into [:svg (merge {:viewBox "0 0 24 24" :fill "none" :stroke "currentColor"
                        :stroke-width 1.6 :stroke-linecap "round" :stroke-linejoin "round"
                        :aria-hidden "true" :focusable "false"}
                       attrs)]
          kids)))
