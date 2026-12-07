;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; YS is released as two tracks, v0 and v1, from one source tree. Each
;; track has its own version number: the `version:` map in Meta, which
;; util/version-bump keeps in sync with the definitions here.
;;
;; A build supports every major version up to its API version. A v0 build
;; (api 0) rejects the `!ys-1` tag; a v1 build (api 1) runs both `!ys-0`
;; and `!ys-1` documents and defaults to v1.

(ns yamlscript.version)

(def v0-version "0.3.8")
(def v1-version "1.0.0-alpha.1")

;; The API version of this build. common/glojure.mk rewrites this line for
;; the Gloat (Glojure) builds. The JVM and GraalVM builds set the
;; ys.api.version system property instead (see common/vars.mk).
(def api-version-default 0)

(def api-version
  (let [property (System/getProperty "ys.api.version")]
    (cond
      (or (nil? property) (= property "")) api-version-default
      (= property "0") 0
      (= property "1") 1
      :else (throw (ex-info (str "Invalid ys.api.version: " property)
                     {:ys.api.version property})))))

;; The version of this build:
(def version
  (case (long api-version)
    0 v0-version
    1 v1-version))

;; The tag that `ys -e` adds to untagged code in this build:
(defn tag-of
  "The code mode tag name of a major version."
  [major]
  (case (long major)
    0 "ys-0"
    1 "ys-1"))

(def default-tag (tag-of api-version))

;; Every major version this build runs, lowest first:
(def supported-majors (vec (range (inc api-version))))

(defn version-of
  "The version of the track for a major version."
  [major]
  (case (long major)
    0 v0-version
    1 v1-version))

;; A prerelease build (1.0.0-alpha.0, later -beta.N or -rc.N) runs only
;; when YS_USE_UNSTABLE_VERSION names its exact version, so every alpha
;; bump asks its users to opt in again. A release build refuses to run
;; while the variable names a prerelease of its own major (a stale
;; setting after the upgrade to stable) and ignores one of another
;; major, so ys-0 keeps running beside an opted in ys-1. The CLIs skip
;; the check for --version and --help.
(def unstable-version-var "YS_USE_UNSTABLE_VERSION")

(defn prerelease?
  "Does a version string have a prerelease suffix (1.0.0-alpha.0)?"
  [version]
  (boolean (re-find #"-" version)))

(defn major-of
  "The major version number of a version string, or nil."
  [version]
  (some-> (re-find #"^(\d+)\." (str version)) second parse-long))

(defn alpha-gate-error
  "The reason this build refuses to run under a YS_USE_UNSTABLE_VERSION
  setting (nil for unset), or nil when it may run. The environment is
  read by the caller at call time: the Gloat AOT snapshots def values."
  ([] (alpha-gate-error version (System/getenv unstable-version-var)))
  ([version setting]
   (if (prerelease? version)
     (when-not (= setting version)
       (str "ys " version " is an alpha release.\n"
         "Set " unstable-version-var "=" version " to use it."))
     (when (and (seq setting) (= (major-of setting) (major-of version)))
       (str "ys " version " is not an alpha release.\n"
         "Unset " unstable-version-var " (it is set to " setting ").")))))

(defn check-alpha!
  "Throw when this build may not run under the current environment."
  []
  (when-let [error (alpha-gate-error)]
    (throw (ex-info error {:type :alpha-gate}))))
