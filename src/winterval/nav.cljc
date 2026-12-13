(ns winterval.nav
  "Where the app is, as a browser history entry, so the phone's back gesture
  steps back through tabs and closes Change plan instead of closing the app.

  A place is the screen plus whether Change plan is open. Its URL is the
  ?tab= deep link (?tab=weeks&edit=plan with the editor open; plain / for
  Today). Pure: winterval.app makes the history calls."
  (:require [com.fulcrologic.guardrails.malli.core :refer [>defn =>]]
            [winterval.malli-specs :as ms]
            [winterval.vocab :as voc]))

(>defn place
  "The app state's place."
  [state]
  [map? => ::ms/place]
  {:tab (:tab state) :plan? (contains? state :plan/draft)})

(>defn from-params
  "The place a URL's `tab` and `edit` query values name. Old tab names open
  their new screen (vocab/tab-aliases); a missing or unknown tab is Today."
  [tab edit]
  [[:maybe :string] [:maybe :string] => ::ms/place]
  (let [t (some-> tab keyword)
        t (get voc/tab-aliases t t)]
    {:tab (if (voc/screens t) t :today) :plan? (= "plan" edit)}))

(>defn search
  "The URL query for a place; empty for Today alone, so the address stays /."
  [{:keys [tab plan?]}]
  [::ms/place => :string]
  (cond plan?          (str "?tab=" (name tab) "&edit=plan")
        (= :today tab) ""
        :else          (str "?tab=" (name tab))))

(>defn href
  "A tab link's href."
  [tab]
  [:keyword => :string]
  (let [s (search {:tab tab :plan? false})]
    (if (= "" s) "./" s)))

(>defn step
  "The history call for a move from `before` to `after` made in the app (a
  tap or a key, not back or forward). `prev` is the place the current entry
  was pushed from, if known.

  Every move pushes an entry, except closing Change plan (Save, Cancel):
  that goes back when the entry before is where it closes to, so back
  doesn't land on the same screen twice, and replaces the entry otherwise."
  [prev before after]
  [[:maybe ::ms/place] ::ms/place ::ms/place => [:maybe ::ms/history-step]]
  (cond
    (= before after)                           nil
    (and (:plan? before) (not (:plan? after))) (if (= prev after) [:back] [:replace after])
    :else                                      [:push after]))

(>defn keeps-plan?
  "Would going back or forward from `here` to `there` close Change plan with
  unsaved changes? Then it stays open instead."
  [here there dirty?]
  [::ms/place ::ms/place :boolean => :boolean]
  (boolean (and dirty? (:plan? here) (not (:plan? there)))))

(>defn traverse
  "Actions that bring the app from `here` to `there` after back or forward.
  Leaving Change plan cancels it; with unsaved changes it stays open on
  Weeks and says how to leave it."
  [here there dirty?]
  [::ms/place ::ms/place :boolean => ::ms/actions]
  (if (keeps-plan? here there dirty?)
    (cond-> []
      (not= :weeks (:tab here)) (conj [:tab :weeks])
      :always                   (conj [:plan/unsaved]))
    (cond-> []
      (not= (:tab here) (:tab there))          (conj [:tab (:tab there)])
      (and (:plan? here) (not (:plan? there))) (conj [:plan/cancel])
      (and (:plan? there) (not (:plan? here))) (conj [:plan/edit]))))
