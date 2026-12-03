(ns winterval.icons-test
  (:require [fulcro-spec.core :refer [specification assertions =>]]
            [winterval.icons :as sut]
            [winterval.model :as model]))

(specification {:covers {`winterval.icons/lift-icon "925b2a,2300eb" `winterval.icons/shapes "04ef9d"
                         `winterval.icons/kb "1afff6,dd3779" `winterval.icons/n "619665"}} "lift-icon"
  (let [svg (sut/lift-icon :swing {:class ["size-4"]})]
    (assertions
      "draws every lift family the app knows"
      (every? #(sut/lift-icon % {}) (keys model/family-index)) => true
      "is a line drawing in the text colour, hidden from screen readers"
      (select-keys (second svg) [:fill :stroke :aria-hidden]) => {:fill "none" :stroke "currentColor" :aria-hidden "true"}
      "takes the caller's attributes"
      (:class (second svg)) => ["size-4"]
      "has nothing for an unknown family"
      (sut/lift-icon :juggle {}) => nil
      "writes coordinates to two decimals, without a trailing .0"
      (get-in svg [4 2 1 :d]) => "M16.1 10.5 L15.5 8.4 Q15.5 7.5 16.4 7.5 H18.8 Q19.7 7.5 19.7 8.4 L19.1 10.5")))
