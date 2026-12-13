(ns winterval.nav-test
  (:require [fulcro-spec.core :refer [specification assertions =>]]
            [winterval.nav :as sut]))

(def today {:tab :today :plan? false})
(def weeks {:tab :weeks :plan? false})
(def editing {:tab :weeks :plan? true})
(def settings {:tab :settings :plan? false})

(specification {:covers {`winterval.nav/place "5e3aa6"}} "place"
  (assertions
    "is the tab and whether a plan draft is open"
    (sut/place {:tab :weeks}) => weeks
    (sut/place {:tab :weeks :plan/draft {}}) => editing))

(specification {:covers {`winterval.nav/from-params "d3717b,dc1462"}} "from-params"
  (assertions
    "reads the tab and the open editor"
    (sut/from-params "stats" nil) => weeks
    (sut/from-params "stats" "plan") => editing
    (sut/from-params "train" nil) => today
    "opens old tab names on their new screen"
    (sut/from-params "plan" nil) => weeks
    (sut/from-params "weeks" "plan") => editing
    (sut/from-params "today" nil) => today
    "opens the guide, which isn't a tab"
    (sut/from-params "guide" nil) => {:tab :guide :plan? false}
    "falls back to Train for a missing or unknown tab"
    (sut/from-params nil nil) => today
    (sut/from-params "nope" "x") => today))

(specification {:covers {`winterval.nav/search "6a726c,d16a96" `winterval.nav/href "c5256d,c34310"}} "search and href"
  (assertions
    "is empty for Train, so the address stays /"
    (sut/search today) => ""
    "names the tab by its label's word, and the editor when open"
    (sut/search settings) => "?tab=settings"
    (sut/search editing) => "?tab=stats&edit=plan"
    (sut/search {:tab :today :plan? true}) => "?tab=train&edit=plan"
    "is read back as the same place, old names included"
    (sut/search (sut/from-params "weeks" "plan")) => "?tab=stats&edit=plan"
    (map #(sut/from-params (second (re-find #"tab=(\w+)" (sut/search %)))
                           (when (:plan? %) "plan"))
         [weeks editing settings {:tab :today :plan? true}])
    => [weeks editing settings {:tab :today :plan? true}]
    "links Train to the app's own page"
    (sut/href :today) => "./"
    (sut/href :weeks) => "?tab=stats"))

(specification {:covers {`winterval.nav/step "f1fa3d"}} "step"
  (assertions
    "records nothing when the place doesn't change"
    (sut/step nil weeks weeks) => nil
    "pushes a tab change, and opening the editor"
    (sut/step nil today weeks) => [:push weeks]
    (sut/step today weeks editing) => [:push editing]
    "pushes a tab change while the editor stays open"
    (sut/step weeks editing {:tab :today :plan? true}) => [:push {:tab :today :plan? true}]
    "goes back on Save or Cancel when the entry before is where the editor closes to"
    (sut/step weeks editing weeks) => [:back]
    "replaces the entry when it was opened from elsewhere (Settings' Change plan)"
    (sut/step settings editing weeks) => [:replace weeks]
    (sut/step nil editing weeks) => [:replace weeks]))

(specification {:covers {`winterval.nav/keeps-plan? "fae7f6" `winterval.nav/traverse "1ad35c,e77d69"}} "traverse"
  (assertions
    "switches tab"
    (sut/traverse settings weeks false) => [[:tab :weeks]]
    (sut/traverse weeks weeks false) => []
    "closes an unchanged editor, as Cancel"
    (sut/traverse editing weeks false) => [[:plan/cancel]]
    (sut/traverse editing settings false) => [[:tab :settings] [:plan/cancel]]
    "keeps an editor with unsaved changes open, on Stats, and says so"
    (sut/keeps-plan? editing weeks true) => true
    (sut/traverse editing weeks true) => [[:plan/unsaved]]
    (sut/traverse {:tab :today :plan? true} settings true) => [[:tab :weeks] [:plan/unsaved]]
    "doesn't keep anything when the editor stays open"
    (sut/keeps-plan? {:tab :today :plan? true} editing true) => false
    (sut/traverse {:tab :today :plan? true} editing true) => [[:tab :weeks]]
    "reopens the editor going forward to it"
    (sut/traverse weeks editing false) => [[:plan/edit]]))
