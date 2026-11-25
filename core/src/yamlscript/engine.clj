;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.engine namespace owns the SCI-coupled runtime state shared
;; across the compiler and SCI evaluator. The portable state lives in
;; yamlscript.global; this namespace re-exports it for compiler code and installs
;; the SCI-aware hooks.

(ns yamlscript.engine
  (:require
   [sci.core :as sci]
   [yamlscript.version :as version]
   [yamlscript.global :as base])
  (:refer-clojure :exclude [create-ns
                            intern
                            ns-name
                            resolve]))

(def main-ns (sci/create-ns 'main))
;; The SCI context of the stream being evaluated. yamlscript.runtime
;; keeps one context per supported major version and sets this one at
;; the top of eval-string.
(def sci-ctx (atom nil))

;; Portable state re-exports (same atom objects as yamlscript.global)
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

(def _ (sci/new-dynamic-var 'ARGS nil {:ns main-ns}))
(def ENV (sci/new-dynamic-var 'ENV nil {:ns main-ns}))
(def PUN (sci/new-dynamic-var 'PUN nil {:ns main-ns}))

(defn get-PUN
  "Return PUN for the current context."
  []
  (sci/eval-string+ @sci-ctx "(var-get (resolve 'PUN))"))

(defn create-ns
  "Create an SCI namespace."
  [ns]
  (sci/create-ns ns))

(defn ns-name
  "Return the symbol name for an SCI namespace."
  [ns]
  (sci/ns-name ns))

(defn resolve
  "Resolve a symbol in the SCI context."
  [sym]
  (sci/resolve @sci-ctx sym))

(defn intern
  "Intern a value into an SCI namespace."
  [ns sym val]
  (sci/intern @sci-ctx ns sym val))

(defn set-underscore
  "Set underscore in the current context."
  [v]
  (sci/alter-var-root _ (constantly v)))

(defn update-environ
  "Update environ in the current context."
  [m]
  (sci/alter-var-root ENV (base/make-environ-updater m)))

;; Route the stdlib's portable hooks at the SCI implementations
(reset! base/underscore-hook set-underscore)
(reset! base/environ-hook update-environ)

(defn update-env
  "Update env in the current context."
  [m]
  (base/update-env m))

(defn reset-env
  "Reset env to its initial state."
  [m]
  (base/reset-env m))

(def FILE (sci/new-dynamic-var 'FILE nil))

(def error-msg-prefix (atom ()))
(defn reset-error-msg-prefix!
  "Reset error msg prefix! to its initial state."
  ([] (reset! error-msg-prefix "Error: "))
  ([prefix] (reset! error-msg-prefix prefix)))
(reset-error-msg-prefix!)

(comment
  )
