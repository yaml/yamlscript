;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.engine
  (:require
   [yamlscript.version :as version]
   [yamlscript.global :as base])
  (:refer-clojure :exclude [create-ns intern ns-name resolve]))

(def main-ns 'main)
(def sci-ctx (atom nil))

(def stream-anchors_ base/stream-anchors_)
(def doc-anchors_ base/doc-anchors_)
(def stream-values base/stream-values)
(def opts base/opts)

(defn stream-major
  "The major version of the YS stream being compiled: the one its tag
  named, or this build's API version."
  []
  (or @base/stream-version version/api-version))

(defn layer-sym
  "The symbol of a var in a standard library layer (ys.vN.layer/name)
  of the stream's major version, for code the compiler emits."
  [layer name]
  (symbol (str "ys.v" (stream-major) "." layer) (str name)))

(def pods (atom []))
(defonce build-xstr (atom nil))

(def PUN (atom nil))
(def FILE (atom nil))

(defn get-PUN [] @PUN)
(defn create-ns [ns] ns)
(defn ns-name [ns] ns)
(defn resolve [sym] (clojure.core/resolve sym))
(defn intern [ns sym val] (clojure.core/intern ns sym val))
(defn set-underscore [v]
  (alter-var-root #'base/_ (constantly v)))
(defn update-environ [m]
  (alter-var-root #'base/ENV (base/make-environ-updater m)))

(reset! base/underscore-hook set-underscore)
(reset! base/environ-hook update-environ)

(defn update-env [m] (base/update-env m))
(defn reset-env [m] (base/reset-env m))

(def error-msg-prefix (atom ()))

(defn reset-error-msg-prefix!
  ([] (reset! error-msg-prefix "Error: "))
  ([prefix] (reset! error-msg-prefix prefix)))

(reset-error-msg-prefix!)
