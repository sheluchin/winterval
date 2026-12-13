(ns winterval.ui
  "shadcn/ui-style components as Replicant hiccup. Class recipes follow
  sheluchin/fulcro-rad-shadcn (io.github.sheluchin.rad-shadcn.ui), minus React.

  All styling is data: `recipes` holds each component's base attributes and
  its option axes (:variant, :size, :active? ...). Classes are vectors of
  strings (Replicant takes a collection for :class).

  There is no tailwind-merge, so a recipe must never put two classes for the
  same CSS property in play at once: anything an option overrides lives in
  that option axis, not in :base."
  (:require [com.fulcrologic.guardrails.malli.core :refer [>defn >defn- =>]]
            [winterval.malli-specs :as ms]))

(def focus-ring
  ["focus-visible:outline-2" "focus-visible:outline-offset-2" "focus-visible:outline-ring"])

(def field-base
  "Shared by input, select and textarea; height and text size come from each."
  {:class ["w-full" "min-w-0" "rounded-md" "border" "border-input" "bg-transparent" "px-3"
           "shadow-xs" "transition-[color,box-shadow]"
           "placeholder:text-muted-foreground" "dark:bg-input/30" "focus-visible:border-ring"
           focus-ring
           "disabled:pointer-events-none" "disabled:cursor-not-allowed" "disabled:opacity-50"]})

(def field-sized ["h-11" "py-1" "text-base"])

(defn- with-classes [m cs] (update m :class into cs))

(def recipes
  {:button
   {:base    {:type  "button"
              :class ["inline-flex" "shrink-0" "cursor-pointer" "items-center" "justify-center"
                      "whitespace-nowrap" "rounded-md" "font-medium"
                      "transition-[color,background-color,border-color,box-shadow,opacity]"
                      focus-ring "disabled:pointer-events-none" "disabled:opacity-50"]}
    :variant {:default     {:class ["bg-primary" "text-primary-foreground" "shadow-xs" "hover:bg-primary/90"]}
              :destructive {:class ["bg-destructive" "text-white" "shadow-xs" "hover:bg-destructive/90"]}
              :outline     {:class ["border" "bg-background" "text-foreground" "shadow-xs"
                                    "hover:bg-accent" "hover:text-accent-foreground"]}
              ;; outline look, destructive text (e.g. "Failed")
              :outline-destructive {:class ["border" "bg-background" "text-destructive" "shadow-xs"
                                            "hover:bg-accent"]}
              :secondary   {:class ["bg-secondary" "text-secondary-foreground" "shadow-xs" "hover:bg-secondary/80"]}
              :ghost       {:class ["text-foreground" "hover:bg-accent" "hover:text-accent-foreground"]}
              :link        {:class ["text-primary" "underline-offset-4" "hover:underline"]}}
    ;; gym-sized: nothing under 44px tall; the main actions are 56px
    :size    {:default {:class ["h-11" "gap-2" "px-4" "py-2" "text-base"]}
              :sm      {:class ["h-11" "min-w-11" "gap-1.5" "px-3" "text-base"]}
              :lg      {:class ["h-14" "gap-2" "px-6" "text-lg"]}
              :touch   {:class ["h-14" "gap-1" "px-2" "text-lg"]}
              :icon    {:class ["size-11" "gap-2" "text-lg"]}
              ;; stepper − / +
              :step    {:class ["size-12" "text-2xl"]}}
    :default {:variant :default :size :default}}

   :badge
   {:base    {:class ["inline-flex" "w-fit" "shrink-0" "items-center" "justify-center" "gap-1" "overflow-hidden"
                      "rounded-md" "border" "px-2" "py-0.5" "text-sm" "font-medium" "whitespace-nowrap"]}
    :variant {:default     {:class ["border-transparent" "bg-primary" "text-primary-foreground"]}
              :secondary   {:class ["border-transparent" "bg-secondary" "text-secondary-foreground"]}
              :destructive {:class ["border-transparent" "bg-destructive" "text-white"]}
              :outline     {:class ["text-foreground"]}}
    :default {:variant :default}}

   :card
   {:base    {:class ["flex" "flex-col" "rounded-xl" "border" "bg-card" "text-card-foreground" "shadow-sm"]}
    ;; :flush drops the padding and gaps, for lists of rows
    :density {:default {:class ["gap-5" "py-6"]}
              :flush   {:class ["gap-0" "py-0"]}}
    :emphasis {:none {:class ["border-border"]}
               :ring {:class ["border-ring"]}}
    :default {:density :default :emphasis :none}}
   :card-header      {:base {:class ["grid" "auto-rows-min" "items-start" "gap-1.5" "px-5"]}}
   :card-title       {:base {:class ["text-xl" "leading-tight" "font-semibold"]}}
   :card-description {:base {:class ["text-base" "text-muted-foreground"]}}
   :card-content     {:base {:class ["px-5"]}}
   :card-footer      {:base {:class ["flex" "items-center" "gap-2" "px-5"]}}

   :input    {:base (with-classes field-base field-sized)}
   :select   {:base (with-classes field-base (conj field-sized "appearance-none"))}
   :textarea {:base (with-classes field-base ["min-h-16" "py-2" "font-mono" "text-xs"])}
   :label    {:base {:class ["grid" "gap-2" "text-sm" "leading-none" "font-medium" "select-none"]}}

   :tabs-list
   {:base {:aria-label "Sections"
           :class ["inline-flex" "min-h-14" "w-full" "items-stretch" "rounded-lg" "bg-muted" "p-1"
                   "text-muted-foreground"]}}
   ;; a link (<a href="?tab=...">): the tab bar is page navigation, not ARIA tabs
   :tab-trigger
   {:base    {:class ["relative" "inline-flex" "flex-1" "cursor-pointer" "items-center" "justify-center" "gap-1.5"
                      "rounded-md" "border" "px-1" "py-1" "text-base"
                      "whitespace-nowrap" "transition-[color,box-shadow]"
                      focus-ring "focus-visible:outline-offset-0"]}
    ;; the current tab is told by shape too, not colour alone: bolder, with
    ;; a bar under its word
    :active? {false {:class ["border-transparent" "font-medium" "text-muted-foreground" "hover:text-foreground"]}
              true  {:aria-current "page"
                     :class ["border-input" "bg-background" "font-semibold" "text-foreground" "shadow-sm"
                             "after:absolute" "after:inset-x-5" "after:bottom-1" "after:h-0.5"
                             "after:rounded-full" "after:bg-current"]}}
    :default {:active? false}}})

;;; Merging attribute maps

(>defn- class-vec
  "Any :class value (nil, string, keyword, nested colls) as a flat vector."
  [c]
  [any? => ::ms/classes]
  (cond (nil? c) [] (string? c) [c] (keyword? c) [(name c)] :else (mapv name (flatten c))))

(>defn merge-attrs
  "Merge attribute maps left to right; :class values concatenate, :on maps
  merge, nils are skipped, anything else is replaced by the later map."
  [& ms]
  [[:* [:maybe map?]] => map?]
  (reduce (fn [acc m]
            (reduce-kv (fn [a k v]
                         (case k
                           :class (update a :class (fnil into []) (class-vec v))
                           :on    (update a :on merge v)
                           (assoc a k v)))
                       acc m))
          {} (remove nil? ms)))

(>defn attrs
  "Attributes for `component`: its base, then the chosen option of every
  option axis, then the caller's `props`. Option keys are removed."
  [component props]
  [[:fn #(contains? recipes %)] [:maybe map?] => map?]
  (let [{:keys [base default] :as r} (recipes component)
        axes (remove #{:base :default} (keys r))
        opts (merge default (select-keys props axes))]
    (apply merge-attrs base
           (concat (for [ax axes] (get-in r [ax (get opts ax)]))
                   [(apply dissoc props axes)]))))

(defn- el [tag component]
  (fn [props & children] (into [tag (attrs component props)] children)))

(def button           (el :button :button))
(def badge            (el :span :badge))
(def card             (el :div :card))
(def card-header      (el :div :card-header))
(def card-title       (el :div :card-title))
(def card-description (el :div :card-description))
(def card-content     (el :div :card-content))
(def card-footer      (el :div :card-footer))
(def select           (el :select :select))
(def label            (el :label :label))
(def tabs-list        (el :nav :tabs-list))
(def tab-trigger      (el :a :tab-trigger))
(defn input [props] [:input (attrs :input props)])
(defn textarea [props] [:textarea (attrs :textarea props)])
