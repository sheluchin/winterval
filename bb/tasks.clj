(ns tasks
  "bb task functions. bb.edn points each task at one of these with :exec-fn;
  babashka.cli parses the options from the :org.babashka/cli metadata and the
  docstring is the task's help text."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.string :as str]))

(defn- sh [& cmd] (apply p/shell cmd))

(defn- lan-ip []
  (try (-> (p/sh "hostname" "-I") :out str/trim (str/split #"\s+") first)
       (catch Exception _ nil)))

(defn- print-urls [port]
  (println (str "Local:  http://localhost:" port))
  (when-let [ip (lan-ip)]
    (println (str "Phone:  http://" ip ":" port "  (same Wi-Fi)"))))

(defn- tailwind-cmd [{:keys [watch minify]}]
  (cond-> ["npx" "@tailwindcss/cli" "-i" "css/app.css" "-o" "public/style.css"]
    minify (conj "--minify")
    watch  (conj "--watch")))

(defn- content-hash
  "First 8 hex chars of the SHA-256 over the files' bytes."
  [paths]
  (let [md (java.security.MessageDigest/getInstance "SHA-256")]
    (doseq [p paths] (.update md (fs/read-all-bytes p)))
    (subs (apply str (map #(format "%02x" %) (.digest md))) 0 8)))

(defn- stamp!
  "Cache-bust the release: point index.html at main.js?v=<hash> and
  style.css?v=<hash>, record the build in a <meta> the app shows in Settings,
  and name the service worker cache after the same hash. Safe to rerun."
  []
  (let [h     (content-hash ["public/js/main.js" "public/style.css"])
        build (str h " " (.format (java.text.SimpleDateFormat. "yyyy-MM-dd HH:mm") (java.util.Date.)))
        asset #"(js/main\.js|style\.css)(\?v=[0-9a-f]+)?"
        with  (str "$1?v=" h)]
    (spit "public/index.html"
          (-> (slurp "public/index.html")
              (str/replace asset with)
              (str/replace #"\s*<meta name=\"winterval-build\"[^>]*>" "")
              (str/replace "<meta charset=\"utf-8\">"
                           (str "<meta charset=\"utf-8\">\n  <meta name=\"winterval-build\" content=\"" build "\">"))))
    (spit "public/sw.js"
          (-> (slurp "public/sw.js")
              (str/replace #"const CACHE = \"winterval-[^\"]*\";" (str "const CACHE = \"winterval-" h "\";"))
              (str/replace asset with)))
    (println (str "Build " build))))

(defn test
  "Run the engine and UI tests on the JVM"
  [_]
  (sh "clojure" "-M:test"))

(defn css
  "Build public/style.css with Tailwind"
  {:org.babashka/cli {:spec {:watch  {:coerce :boolean :alias :w :desc "Rebuild on change"}
                             :minify {:coerce :boolean :default true :negatable true
                                      :desc "Minify output"}}}}
  [opts]
  (apply sh (tailwind-cmd opts)))

(defn dev
  "Tailwind watch + shadow-cljs watch with hot reload (port set in shadow-cljs.edn)"
  {:org.babashka/cli {:spec {:port {:coerce :long :default 8080
                                    :desc "Port shown in the printed URLs; must match :dev-http"}}}}
  [{:keys [port]}]
  (sh "npm" "install" "--silent")
  (apply sh (tailwind-cmd {:minify false}))
  (let [tw (p/process (tailwind-cmd {:watch true :minify false}) {:inherit true})]
    (print-urls port)
    (try (sh "npx" "shadow-cljs" "watch" "app")
         (finally (p/destroy-tree tw)))))

(defn release
  "Minified CSS + optimized JS into public/, ready to host"
  {:org.babashka/cli {:spec {:test {:coerce :boolean :default true :negatable true
                                    :desc "Run tests first"}}}}
  [{:keys [test]}]
  (when test (sh "clojure" "-M:test"))
  (sh "npm" "install" "--silent")
  (apply sh (tailwind-cmd {:minify true}))
  (sh "npx" "shadow-cljs" "release" "app")
  (stamp!)
  (println "Release build in public/. Host that folder over HTTPS to install on Android."))

(defn serve
  "Serve the release build on the LAN, for testing from a phone"
  {:org.babashka/cli {:spec {:port {:coerce :long :default 8090 :alias :p :desc "Port"}
                             :dir  {:default "public" :desc "Directory to serve"
                                    :validate {:pred fs/directory?
                                               :ex-msg (fn [{:keys [value]}]
                                                         (str "Not a directory: " value
                                                              ". Run bb release first."))}}}}}
  [{:keys [port dir]}]
  (require 'babashka.http-server)
  (print-urls port)
  ;; no-cache: the browser must revalidate, so a refresh always gets the latest build
  ((resolve 'babashka.http-server/exec) {:port port :dir dir
                                          :headers {"Cache-Control" "no-cache"}}))

(defn- with-kg [cycle role kg]
  (if kg
    (update cycle :cycle/tracks update-vals
            #(cond-> % (= role (:track/role %)) (assoc :track/kg kg)))
    cycle))

(defn plan
  "Print the projected week-by-week plan for the example cycle"
  {:org.babashka/cli {:spec {:light {:coerce :long :desc "Light bell kg for both lifts (default 16)"}
                             :heavy {:coerce :long :desc "Heavy bell kg for both lifts (default 24)"}}}}
  [{:keys [light heavy]}]
  (require 'winterval.engine 'winterval.model)
  (let [plan* (resolve 'winterval.engine/plan)
        fmt   (resolve 'winterval.engine/fmt-rx)
        cycle (-> @(resolve 'winterval.model/swing+cp-cycle)
                  (with-kg :light light)
                  (with-kg :heavy heavy))
        ex    @(resolve 'winterval.model/exercises)
        label (fn [id] (let [t (get-in cycle [:cycle/tracks id])]
                         (str (get-in ex [(:track/exercise t) :exercise/name])
                              " " (name (:track/role t)))))]
    (doseq [{:keys [week days]} (plan* cycle ex)]
      (println (str "Week " week))
      (doseq [[{:keys [day rx]} d] (map vector days (:cycle/week cycle))
              [id r] (map vector (:day/slots d) rx)]
        (println (format "  %s  %-22s %s" day (label id) (fmt r)))))))

(defn clean
  "Delete build output and caches"
  [_]
  (doseq [d ["public/js" ".shadow-cljs" ".cpcache"]]
    (fs/delete-tree d))
  (fs/delete-if-exists "public/style.css")
  (println "Cleaned."))
