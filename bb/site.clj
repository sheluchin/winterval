(ns site
  "Hosting the release build: a local certificate authority, and an nginx
  container serving public/ over HTTPS, on a server or on this machine.
  Settings live in deploy/site.edn, nginx's in deploy/nginx.conf, and the
  server's address and paths in deploy/.env (`server-env`), out of git.

  Why HTTPS on a LAN: the service worker (offline use) and the browser's
  persistent-storage grant only exist in a secure context, and the phone's
  data belongs to one origin, so the address must not change.

  Private keys stay in deploy/certs/ (git-ignored). Everything else is
  rebuilt from git: `bb certs` makes what's missing, `bb deploy` does the
  rest and is safe to rerun."
  (:require [babashka.fs :as fs]
            [babashka.process :as p]
            [clojure.edn :as edn]
            [clojure.string :as str]))

(def cert-dir "deploy/certs")
(def stage-dir "target/deploy")
(def label "winterval.config")

(defn config [] (edn/read-string (slurp "deploy/site.edn")))

(def env-file
  "A plain .env file of the server settings, for setups without 1Password.
  Git-ignored."
  "deploy/.env")

(def server-env
  "The settings that say where the server is, kept out of git: each key's
  variable, whether it's required, and what it holds."
  {:ssh  ["WINTERVAL_SSH" true "SSH host (an ~/.ssh/config alias works)"]
   :dir  ["WINTERVAL_DIR" true "directory on the server for site/, conf/ and certs/"]
   :bind ["WINTERVAL_BIND" false "address to publish port 443 on; empty for every address"]})

(defn- parse-env
  "KEY=value lines, as in a .env file: comments, blank lines and `export`
  are skipped, and one pair of quotes around a value is dropped."
  [s]
  (into {} (keep (fn [l]
                   (when-let [[_ k v] (re-matches #"\s*(?:export\s+)?([A-Za-z_]\w*)\s*=\s*(.*?)\s*" l)]
                     [k (str/replace v #"^([\"'])(.*)\1$" "$2")])))
        (str/split-lines s)))

(defn- op-environment
  "The 1Password Environment `env-name` as {variable value}, through the
  1Password CLI (2.42+; the desktop app may ask to allow it). nil when
  there is no `op`."
  [env-name]
  (when (fs/which "op")
    (let [r (p/shell {:continue true :out :string :err :string}
                     "op" "environment" "secret" "list" env-name "--reveal" "--format=dotenv")]
      (if (zero? (:exit r))
        (parse-env (:out r))
        (throw (ex-info (str "1Password didn't give the Environment \"" env-name "\": "
                             (str/trim (:err r))) {}))))))

(defn- pick
  "`server-env` from `sources`, maps of {variable value}, the first that
  has a value winning."
  [sources]
  (into {} (keep (fn [[k [var]]] (when-let [v (some #(not-empty (get % var)) sources)] [k v])))
        server-env))

(defn- missing [cfg]
  (for [[k [var req? what]] server-env :when (and req? (not (cfg k)))] (str var ": " what)))

(defn server-config
  "`server-env` from, first to last: the shell's variables, deploy/.env, and
  the 1Password Environment named by site.edn's :op-environment, which is
  only asked when the others leave a required one unset. Throws, saying
  what's missing, unless the required ones are set."
  []
  (let [local (cond-> [(into {} (System/getenv))]
                (fs/exists? env-file) (conj (parse-env (slurp env-file))))
        op    (:op-environment (config))
        cfg   (pick local)
        cfg   (if (and (seq (missing cfg)) op)
                (pick (conj local (op-environment op)))
                cfg)
        miss  (missing cfg)]
    (when (seq miss)
      (throw (ex-info (str "The server settings aren't set. Put them in the 1Password Environment \""
                           op "\", " env-file " or the shell. Missing:\n  " (str/join "\n  " miss)) {})))
    cfg))

(defn- cert [f] (str cert-dir "/" f))

(defn- ok? [& cmd] (zero? (:exit (apply p/shell {:continue true :out :string :err :string} cmd))))

(defn- out [& cmd] (str/trim (:out (apply p/shell {:out :string :err :string} cmd))))

;; --- Certificates ---------------------------------------------------------------

(def leaf-days
  "Chrome caps publicly trusted certificates at 398 days; staying under it
  costs nothing. `bb deploy` renews the certificate 30 days before it ends."
  397)

(defn- make-ca! []
  (fs/create-dirs cert-dir)
  (p/shell "openssl" "req" "-x509" "-new" "-nodes"
           "-newkey" "ec" "-pkeyopt" "ec_paramgen_curve:prime256v1"
           "-keyout" (cert "ca.key") "-out" (cert "ca.crt") "-days" "3650"
           "-subj" "/CN=winterval local CA"
           "-addext" "basicConstraints=critical,CA:TRUE"
           "-addext" "keyUsage=critical,keyCertSign,cRLSign")
  (fs/set-posix-file-permissions (cert "ca.key") "rw-------")
  (println "New CA in" cert-dir ". Install ca.crt on the phone once: see `bb certs --help`."))

(defn- leaf-ok?
  "The server certificate exists, names `host`, comes from the current CA,
  and has more than 30 days left."
  [host]
  (and (fs/exists? (cert "server.crt"))
       (ok? "openssl" "verify" "-CAfile" (cert "ca.crt") (cert "server.crt"))
       (ok? "openssl" "x509" "-checkend" (str (* 30 24 3600)) "-noout" "-in" (cert "server.crt"))
       (str/includes? (out "openssl" "x509" "-noout" "-ext" "subjectAltName" "-in" (cert "server.crt"))
                      (str "DNS:" host))))

(defn- make-leaf! [host]
  (let [ext (str (fs/create-temp-file {:prefix "winterval-ext"}))
        csr (str (fs/create-temp-file {:prefix "winterval-csr"}))]
    (spit ext (str "subjectAltName=DNS:" host "\n"
                   "basicConstraints=critical,CA:FALSE\n"
                   "keyUsage=critical,digitalSignature\n"
                   "extendedKeyUsage=serverAuth\n"))
    (p/shell "openssl" "req" "-new" "-nodes"
             "-newkey" "ec" "-pkeyopt" "ec_paramgen_curve:prime256v1"
             "-keyout" (cert "server.key") "-out" csr "-subj" (str "/CN=" host))
    (p/shell "openssl" "x509" "-req" "-in" csr "-CA" (cert "ca.crt") "-CAkey" (cert "ca.key")
             "-CAcreateserial" "-out" (cert "server.crt") "-days" (str leaf-days) "-extfile" ext)
    (fs/set-posix-file-permissions (cert "server.key") "rw-------")
    (fs/delete-if-exists ext)
    (fs/delete-if-exists csr)
    (println "New certificate for" host)))

(defn ensure-certs!
  "The CA if there is none, and a server certificate for `host` unless the
  current one is still good (or `force`)."
  [host force]
  (when-not (and (fs/exists? (cert "ca.crt")) (fs/exists? (cert "ca.key")))
    (make-ca!))
  (when (or force (not (leaf-ok? host)))
    (make-leaf! host)))

(defn certs
  "Make the local CA (once) and a certificate for deploy/site.edn's :host.

  Install the CA on the phone once, then every certificate it signs is
  trusted: open https://<host>/ca.crt (accept the warning this one time),
  then Android Settings → Security → Encryption & credentials → Install a
  certificate → CA certificate, and pick the downloaded file."
  {:org.babashka/cli {:spec {:force {:coerce :boolean :desc "Make a new server certificate even if the current one is good"}}}}
  [{:keys [force]}]
  (let [{:keys [host]} (config)]
    (ensure-certs! host force)
    (println (out "openssl" "x509" "-noout" "-subject" "-enddate" "-in" (cert "server.crt")))
    (println "CA" (out "openssl" "x509" "-noout" "-fingerprint" "-sha256" "-in" (cert "ca.crt")))))

;; --- Container --------------------------------------------------------------------

(defn- sh-quote [s] (str "'" (str/replace (str s) "'" "'\\''") "'"))

(defn- mounts [dir]
  ["-v" (str dir "/site:/usr/share/nginx/html:ro")
   ;; directories, not single files: rsync replaces files by renaming, and a
   ;; single-file bind mount would keep showing the old one
   "-v" (str dir "/conf:/etc/nginx/conf.d:ro")
   "-v" (str dir "/certs:/etc/nginx/certs:ro")])

(defn- run-args
  "`docker run` arguments for the container, labelled with a hash of
  themselves so a rerun can tell whether the container is still current."
  [{:keys [container image]} bind port dir]
  (let [args (concat ["-d" "--name" container "--restart" "unless-stopped"
                      "-p" (str (when bind (str bind ":")) port ":443")]
                     (mounts dir) [image])
        h    (format "%08x" (hash (vec args)))]
    (concat ["--label" (str label "=" h)] args)))

(defn- apply-script
  "Shell script that checks the nginx config, then reloads the container if
  it already runs with these settings, or (re)creates it."
  [{:keys [container image] :as cfg} bind port dir]
  (let [args (run-args cfg bind port dir)
        want (second (str/split (second args) #"="))
        q    #(str/join " " (map sh-quote %))]
    (str "set -eu\n"
         "docker run --rm --entrypoint nginx " (q (mounts dir)) " " (sh-quote image) " -t -q\n"
         "have=$(docker inspect -f '{{index .Config.Labels \"" label "\"}}' " (sh-quote container) " 2>/dev/null || true)\n"
         "running=$(docker inspect -f '{{.State.Running}}' " (sh-quote container) " 2>/dev/null || true)\n"
         "if [ \"$have\" = " (sh-quote want) " ] && [ \"$running\" = true ]; then\n"
         "  docker exec " (sh-quote container) " nginx -s reload && echo 'nginx reloaded'\n"
         "else\n"
         "  docker rm -f " (sh-quote container) " >/dev/null 2>&1 || true\n"
         "  docker run " (q args) " >/dev/null && echo 'container started'\n"
         "fi\n")))

(defn- check-csp!
  "Throw unless deploy/nginx.conf's Content-Security-Policy allows each
  inline <script> in public/index.html by its sha256 hash: a stale hash
  would block the script on the phone, and the theme would flash again."
  []
  (let [conf    (slurp "deploy/nginx.conf")
        sha256  #(.encodeToString (java.util.Base64/getEncoder)
                                  (.digest (java.security.MessageDigest/getInstance "SHA-256")
                                           (.getBytes ^String % "UTF-8")))
        missing (for [[_ body] (re-seq #"(?s)<script>(.*?)</script>" (slurp "public/index.html"))
                      :let  [h (str "'sha256-" (sha256 body) "'")]
                      :when (not (str/includes? conf h))]
                  h)]
    (when (seq missing)
      (throw (ex-info (str "public/index.html has an inline script that deploy/nginx.conf's "
                           "Content-Security-Policy doesn't allow. Put " (str/join " " missing)
                           " in its script-src.") {})))))

(defn- stage!
  "target/deploy/: the site (public/ plus the CA certificate to install),
  nginx's config and the server certificate, laid out as on the server."
  []
  (check-csp!)
  (fs/delete-tree stage-dir)
  (fs/copy-tree "public" (str stage-dir "/site"))
  (fs/copy (cert "ca.crt") (str stage-dir "/site/ca.crt"))
  (fs/create-dirs (str stage-dir "/conf"))
  (fs/copy "deploy/nginx.conf" (str stage-dir "/conf/default.conf"))
  (fs/create-dirs (str stage-dir "/certs"))
  (doseq [f ["server.crt" "server.key"]]
    (fs/copy (cert f) (str stage-dir "/certs/" f))))

(defn- lookup
  "`host`'s address from the system resolver. .local names need nss-mdns,
  which a Linuxbrew curl and bb's own lookup don't use; getent does."
  [host]
  (let [r (p/shell {:continue true :out :string :err :string} "getent" "hosts" host)]
    (when (zero? (:exit r)) (first (str/split (str/trim (:out r)) #"\s+")))))

(defn- build-id [html]
  (second (re-find #"name=\"winterval-build\" content=\"([^\"]+)\"" html)))

(defn- verify!
  "Fetch the page through HTTPS, trusting only our CA, and check it is the
  build just deployed."
  [host port resolve-ip]
  (let [want (build-id (slurp "public/index.html"))
        url  (str "https://" host (when (not= 443 port) (str ":" port)) "/")
        cmd  (cond-> ["curl" "-sS" "--max-time" "5" "--cacert" (cert "ca.crt")]
               resolve-ip (into ["--resolve" (str host ":" port ":" resolve-ip)])
               true       (conj url))]
    (loop [i 0]
      (let [r   (apply p/shell {:continue true :out :string :err :string} cmd)
            got (build-id (:out r))]
        (cond (= want got) (println "Live at" url "build" got)
              (< i 10)     (do (Thread/sleep 500) (recur (inc i)))
              :else        (throw (ex-info (str "Deployed, but " url " doesn't serve build " want
                                                ": " (or got (str/trim (:err r)))) {})))))))

(defn deploy
  "Build the release, then serve it over HTTPS from an nginx container on
  the server in deploy/.env (or here with --local), and check it's live.
  Safe to rerun: certificates are renewed when due, files synced, and the
  container reloaded, or recreated when its settings changed."
  {:org.babashka/cli {:spec {:build {:coerce :boolean :default true :negatable true
                                     :desc "Run `bb release` (with tests) first"}
                             :local {:coerce :boolean
                                     :desc "Run the container on this machine (see :local in deploy/site.edn)"}}}}
  [{:keys [build local]}]
  (let [{:keys [host port] :as cfg} (config)
        {:keys [ssh dir bind]} (when-not local (server-config))]
    (when build (p/shell "bb" "release"))
    (ensure-certs! host false)
    (stage!)
    (if local
      ;; rsync into place like on the server, so the running container's
      ;; directory mounts stay the same directories
      (let [{lport :port ldir :dir} (:local cfg)
            ldir (str (fs/absolutize ldir))]
        (fs/create-dirs ldir)
        (p/shell "rsync" "-a" "--delete" (str stage-dir "/") (str ldir "/"))
        (p/shell "sh" "-c" (apply-script cfg nil lport ldir))
        (verify! host lport "127.0.0.1"))
      (let [;; one SSH connection for every step: one key touch
            ctl ["-o" "ControlMaster=auto" "-o" (str "ControlPath=" (fs/temp-dir) "/winterval-ssh-%C")
                 "-o" "ControlPersist=60"]]
        (apply p/shell "ssh" (concat ctl [ssh "mkdir" "-p" dir]))
        (p/shell "rsync" "-a" "--delete" "-e" (str/join " " (cons "ssh" ctl))
                 (str stage-dir "/") (str ssh ":" dir "/"))
        (apply p/shell {:in (apply-script cfg bind port dir)} "ssh" (concat ctl [ssh "sh" "-s"]))
        (verify! host port (or (lookup host)
                               (throw (ex-info (str "Deployed, but " host " doesn't resolve here: "
                                                    "publish the name on the LAN (mDNS) first.") {}))))))))
