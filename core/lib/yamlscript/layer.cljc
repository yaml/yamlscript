;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.layer namespace builds the thin ys.v0.* and ys.v1.* layers
;; over the shared yamlscript.* standard library. A layer namespace calls
;; (inherit! 'ys.v1.std 'yamlscript.std) and then defines what differs in
;; that major version. YS code only ever names the layers; yamlscript.* is
;; an implementation detail.
;;
;; inherit! interns a copy of every public var of the base namespace into
;; the layer namespace, keeping the var metadata (so macros stay macros
;; and docstrings and arglists survive). A var the layer defined itself
;; is left alone, so overrides survive a refresh!. The runtimes that
;; patch the base namespaces after loading (the Glojure runtime interns
;; its native implementations into yamlscript.std) call refresh! afterwards
;; so the layers see the patches.
;;
;; Dynamic vars are copied as dynamic vars, but a binding of the copy is
;; not seen by base code that reads the original.

(ns yamlscript.layer)

;; The layers are found by name rather than through a registry that
;; inherit! fills: the Glojure AOT build snapshots var values and runs no
;; load time side effects, so such a registry is empty inside a Gloat
;; binary.
(defn layers
  "Pairs of layer namespace symbol and base namespace symbol for every
  loaded ys.vN.X layer over yamlscript.X."
  []
  (for [ns (all-ns)
        :let [[_ name] (re-matches #"ys\.v\d+\.(.+)" (str (ns-name ns)))]
        :when name
        :let [base-sym (symbol (str "yamlscript." name))]
        :when (find-ns base-sym)]
    [(ns-name ns) base-sym]))

(defn- layer-var?
  "True when the mapping is a var interned in the layer itself."
  [layer existing]
  (and (var? existing)
    (= (ns-name layer) (some-> existing meta :ns ns-name))))

(defn- own-var?
  "True when the layer defined this var itself (an override)."
  [layer existing]
  (and (layer-var? layer existing)
    (not (::inherited (meta existing)))))

(def ^:private source-keys
  [:ns :name :file :line :column :end-line :end-column])

(defn- inherit-var! [layer sym base-var]
  (let [m (meta base-var)
        existing (get (ns-map layer) sym)]
    (when (and (bound? base-var) (not (own-var? layer existing)))
      ;; A clojure.core refer (or class) of the same name goes silently:
      (when (and existing (not (layer-var? layer existing)))
        (ns-unmap layer sym))
      (let [v (intern layer sym @base-var)]
        (alter-meta! v merge
          (apply dissoc m source-keys)
          {::inherited true})
        ;; SCI (babashka) and glojure read the flag from the :dynamic meta
        ;; merged above; JVM Clojure needs the explicit call.
        (when (:dynamic m)
          #?(:bb nil
             :clj (.setDynamic ^clojure.lang.Var v)
             :default nil))
        v))))

(defn inherit!
  "Make the layer namespace a copy of the base namespace: every public
  var of base-sym is interned into layer-sym with its metadata. Vars the
  layer already defined itself are kept."
  [layer-sym base-sym]
  (let [layer (create-ns layer-sym)]
    (doseq [[sym base-var] (ns-publics base-sym)]
      (inherit-var! layer sym base-var))
    nil))

(defn refresh!
  "Re-inherit every loaded layer, picking up vars that were interned or
  rebound in the base namespaces after the layers loaded."
  []
  (doseq [[layer-sym base-sym] (layers)]
    (inherit! layer-sym base-sym)))

(comment
  )
