;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.composer is responsible for converting a stream of YAML
;; parse events into a tree of nodes.

(ns yamlscript.composer
  (:require
   [clojure.string :as str]
   [yamlscript.version :as version]
   [yamlscript.common]
   [yamlscript.global :as global]
   [yamlscript.util :as util])
  (:refer-clojure))

(comment
  [;
   :%  ; block mapping
   :-  ; block sequence
   :%% ; flow mapping
   :-- ; flow sequence

   :=  ; plain scalar
   :$  ; double quoted scalar
   :'  ; single quoted scalar
   :|  ; literal block scalar
   :>  ; folded block scalar

   :!  ; tag
   :&  ; anchor
   :*])  ; alias

(declare compose-events)

; !ys-0               (code, v0)
; !ys-0:              (data, v0)
; !ys-1              (code, v1)
; !ys-1:             (data, v1)
; !yaml               (bare)
; !YS-v0              (code)
; !YS-v0:             (data)
; !yamlscript/v0      (code)
; !yamlscript/v0:     (data)

;; TODO:
;; * Support function call tags at top level: !ys-0:first

;; The first ys tag of a stream selects the YS major version and the mode.
;; A build supports every major version up to its API version, so a v0
;; build rejects the !ys-1 tags (telling the user to get a v1 build).
(def ys-tags
  {"ys-0" [0 "code"]
   "ys-0:" [0 "data"]
   "ys-1" [1 "code"]
   "ys-1:" [1 "data"]
   ;; The forms below are deprecated:
   "YS-v0" [0 "code"]
   "YS-v0:" [0 "data"]
   "yamlscript/v0" [0 "code"]
   "yamlscript/v0:" [0 "data"]
   "yamlscript/v0/bare" [0 "bare"]
   "yamlscript/v0/data" [0 "data"]
   "yamlscript/v0/code" [0 "code"]})

(defn supported-ys-tag?
  "Is the tag a first ys tag that this build supports?"
  [tag]
  (boolean
    (when-let [[major] (get ys-tags tag)]
      (<= major version/api-version))))

(defn check-ys-tag-major!
  "Die when the tag (looked up by key, its ys-N prefix) belongs to a
  major version newer than this build."
  [key tag]
  (when-let [[major] (get ys-tags key)]
    (when (> major version/api-version)
      (util/die "'!" tag "' needs a v" major " build of ys; "
        "this is ys " version/version))))

(def first-ys-tags
  (str "'ys-0', 'ys-0:'"
    (when (>= version/api-version 1) ", 'ys-1', 'ys-1:'")))

(defn get-ys-tag
  "Get the YS tag from a top level node. Currently (v0) there are a few
  different variations of the YS tag that are supported. For v1 we'll likely
  only support !ys-0 !ys-0: !ys-1 !ys-1:. The !ys-0 form allows 0-n function
  call tags to follow it: !ys-0:reverse:rest for example."
  [node]
  (if-let [tag (some-> (:! node) str)]
    (cond
      (or (contains? #{"ys" "ys:" "bare" "data" "code"} tag)
          (supported-ys-tag? tag))
      [tag (dissoc node :!)]

      (re-find #"^ys(?:-\d+)?:" tag)
      (let [prefix (second (re-find #"^(ys(?:-\d+)?):" tag))
            _ (check-ys-tag-major! prefix tag)
            _ (when-not (or (= "ys" prefix) (supported-ys-tag? prefix))
                (util/die "Invalid tag: !" tag))
            data-mode? (str/ends-with? tag ":")
            end (if data-mode? (dec (count tag)) (count tag))
            function-tag (subs tag (count prefix) end)
            ys-tag (if data-mode? prefix (str prefix ":"))]
        [ys-tag (assoc node :! function-tag)])

      (str/starts-with? tag "tag:yaml.org,2002:") [nil node]
      :else (do (check-ys-tag-major! tag tag)
                (util/die "Invalid tag: !" tag)))
    [nil node]))

(comment
  (get-ys-tag {:! "yamlscript/v0/data"
               :- [{:= "foo"}]})
  )

(defn compose
  "Compose YAML parse events into an initial tree form."
  ([events]
   (let [ctx {:init false,  ;; Initial ys tag has been seen
              :version nil, ;; YS major version of the initial tag
              :first true,  ;; First document node in stream
              :last true,   ;; Last document node in stream
              }]
     (compose events ctx)))
  ([events ctx]
   (when (:first ctx)
     (reset! global/stream-version nil))
   (let [node (or
                (-> events compose-events first)
                {:+ "code", := ""})  ;; Support empty stream (no events)

         ;; Get the YS tag from the node
         [ys-tag node] (get-ys-tag node)

         mode (fn [mode] (assoc node :+ mode))

         ys-pair? (fn [node]
                    (let [key1-tag (get-in node [:% 0 :!])
                          key1-val (get-in node [:% 0 :=])
                          val1 (get-in node [:% 1])]
                      (if (and (= "YS" key1-tag) (= "v0" key1-val))
                        (if (= {:= ""} val1)
                          true
                          (util/die
                            "Values not yet supported for '!YS v0:' key"))
                        false)))

         ;; The first ys tag selects the YS version (and the mode):
         version (fn [ctx major]
                   (reset! global/stream-version major)
                   (assoc ctx :version major))

         [node ctx]
         (if ys-tag
           (if-not (:init ctx)
             ;; First ys tag must be one of the ys-tags:
             (if-let [[major mode-name] (get ys-tags ys-tag)]
               [(mode mode-name) (version ctx major)]
               (util/die "Invalid tag: '!" ys-tag "'\n"
                 "First ys tag must be one of these: " first-ys-tags))
             ;; Subsequent ys tags must be one of these:
             [(case ys-tag
                "ys" (mode "code")
                "ys:" (mode "data")
                "yaml" (mode "bare")
                ;; These 3 are deprecated:
                "bare" (mode "bare")
                "data" (mode "data")
                "code" (mode "code")
                (util/die "Invalid tag: !" ys-tag))
              ctx])
           (if (ys-pair? node)
             (let [node (mode "bare")]
               [(assoc-in node [:%]
                  (vec (drop 2 (get-in node [:%]))))
                (version ctx 0)])
             [node ctx]))

         ctx (if (re-find #"^(?:code|data|bare)$" (str (:+ node)))
               (assoc ctx :init true)
               ctx)
         node (if (:+ node) node (assoc node :+ "bare"))
         node (if (or
                    (= node {:+ "bare", :% []})
                    (= node {:+ "data", := ""}))
                {:+ "code", := ""}
                node)]
     [node ctx])))

(defn compose-mapping
  "Compose a YAML mapping event range into a mapping node."
  [events]
  (let [[event & events] events
        {anchor :& tag :! flow :flow} event
        {start :<} (meta event)
        mark (if flow :%% :%)]
    (loop [coll []
           events events]
      (let [event (first events)]
        (if (= "-MAP" (:+ event))
          (let [{end :>} (meta event)
                node {}
                node (if anchor (assoc node :& anchor) node)
                node (if tag (assoc node :! tag) node)
                node (assoc node mark coll)]
            [(with-meta
               node
               {:< start
                :> end})
             (rest events)])
          (let [[key events] (compose-events events)
                [val events] (compose-events events)]
            (recur (conj coll key val) events)))))))

(defn compose-sequence
  "Compose a YAML sequence event range into a sequence node."
  [events]
  (let [[event & events] events
        {anchor :& tag :! flow :flow} event
        {start :<} (meta event)
        mark (if flow :-- :-)]
    (loop [coll []
           events events]
      (let [event (first events)]
        (if (= "-SEQ" (:+ event))
          (let [{end :>} (meta event)
                node {}
                node (if anchor (assoc node :& anchor) node)
                node (if tag (assoc node :! tag) node)
                node (assoc node mark coll)]
            [(with-meta
               node
               {:< start
                :> end})
             (rest events)])
          (let [[elem events] (compose-events events)]
            (recur (conj coll elem) events)))))))

(defn compose-scalar
  "Compose a YAML scalar event into a scalar node with style metadata."
  [events]
  (let [[event & events] events
        {anchor :& tag :!} event
        key (some #{:= :$ :' :| :>} (keys event))
        {value key} event
        node {}
        node (if anchor (assoc node :& anchor) node)
        node (if tag (assoc node :! tag) node)
        node (assoc node key value)
        node (with-meta node (meta event))]
    [node events]))

(defn compose-alias
  "Compose a YAML alias event into an alias node."
  [events]
  (let [[event & events] events
        {value :*} event
        node {:* value}
        node (with-meta node (meta event))]
    [node events]))

(defn compose-events
  "Dispatch the next parser event to the matching compose function."
  [events]
  (case (:+ (first events))
    "+MAP" (compose-mapping events)
    "+SEQ" (compose-sequence events)
    "=VAL" (compose-scalar events)
    "=ALI" (compose-alias events)
    []))

(comment
  )
