;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; YS is a programming language that is hosted by Clojure platforms.
;; It can be used to add scripting to abilities to YAML files.

;; The yamlscript.compiler is responsible for converting YS code to Clojure
;; code. It does this by sending the input through a stack of 7 transformation
;; libraries.

(ns yamlscript.compiler
  (:require
   [clojure.edn]
   [clojure.pprint :as pprint]
   [clojure.string :as str]
   [yamlscript.builder]
   [yamlscript.common]
   [yamlscript.composer]
   [yamlscript.constructor]
   [yamlscript.engine]
   [yamlscript.parser]
   [yamlscript.printer]
   [yamlscript.references :as references]
   [yamlscript.resolver]
   [yamlscript.transformer]
   [yamlscript.debug :as debug])
  (:refer-clojure :exclude [compile]))

(defn parse-events-to-groups
  "Split parser events into one event group per YAML document."
  [events]
  (->> events
    (reduce
      (fn [acc ev]
        (if (= (:+ ev) "+DOC")
          (conj acc [ev])
          (update acc (dec (count acc)) conj ev)))
      [[]])
    (map #(remove (fn [ev] (= "DOC" (subs (:+ ev) 1))) %1))))

(defn- record-document [observer events code]
  (when observer
    (observer {:code code :source-line (or (first (:< (meta (first events)))) 0)}))
  code)

(defn used-anchor-names [events]
  (set (mapcat
        (fn [event]
          (concat (when (:* event) [(:* event)])
                  (map second
                       (re-seq references/re-anchor
                               (or (:= event)
                                   (when (:* event) (str "*" (:* event)))
                                   ""))))) events)))

(defn compile
  "Convert YAMLScript code string to an equivalent Clojure code string."
  ([yamlscript-string] (compile yamlscript-string nil))
  ([^String yamlscript-string observer]
   (when (System/getenv "YS_SHOW_PARSER_INPUT")
     (debug/WWW "parser-input" yamlscript-string))
   (binding [references/*anchors* (atom {})]
     (let [events (yamlscript.parser/parse yamlscript-string)
           groups (parse-events-to-groups events)
           n (count groups)
           ctx {:first nil :last nil :init nil}
           blocks (loop [[events & groups] groups, ctx ctx, blocks [], i 1]
                    (let [ctx (assoc ctx
                                     :first (= i 1)
                                     :last (>= i n))
                          [node ctx] (yamlscript.composer/compose events ctx)
                          blocks (conj blocks
                                       (binding [references/*document*
                                                 (references/document-position blocks)
                                                 references/*stream-size-known?*
                                                 (some? (references/known-stream-size blocks))
                                                 references/*used-anchors*
                                                 (used-anchor-names
                                                  (mapcat identity
                                                          (cons events groups)))]
                                         (-> node
                                             yamlscript.resolver/resolve
                                             yamlscript.builder/build
                                             yamlscript.transformer/transform
                                             (yamlscript.constructor/construct ctx)
                                             yamlscript.printer/print
                                             (#(record-document observer events %)))))]
                      (if (seq groups)
                        (recur groups ctx blocks (inc i))
                        blocks)))]
       (str/join "" blocks)))))

(defmacro value-time
  "Evaluate body and return its value with the elapsed time string."
  [& body]
  `(let [s# (new java.io.StringWriter)]
     (binding [*out* s#]
       [(time ~@body)
        (.replaceAll (str s#) "[^0-9\\.]" "")])))

(defn stage-with-options
  "Run one compiler stage, optionally printing debug output and timing."
  [stage-name stage-fn input-args]
  (if (get-in @yamlscript.engine/opts [:debug-stage stage-name])
    (let [[value time] (value-time (apply stage-fn input-args))]
      (printf "*** %-9s *** %s ms\n\n" stage-name time)
      (pprint/pprint value)
      (println)
      value)
    (apply stage-fn input-args)))

(defn compile-with-options
  "Convert YAMLScript code string to an equivalent Clojure code string."
  ([yamlscript-string] (compile-with-options yamlscript-string nil))
  ([^String yamlscript-string observer]
   (when (System/getenv "YS_SHOW_PARSER_INPUT")
     (debug/WWW "parser-input" yamlscript-string))
   (binding [references/*anchors* (atom {})]
     (let [events (stage-with-options "parse"
                                      yamlscript.parser/parse [yamlscript-string])
           groups (parse-events-to-groups events)
           n (count groups)
           ctx {:first nil :last nil :init nil}
           blocks (loop [[events & groups] groups, ctx ctx, blocks [], i 1]
                    (let [ctx (assoc ctx
                                     :first (= i 1)
                                     :last (>= i n))
                          [node ctx]
                          (stage-with-options "compose"
                                              yamlscript.composer/compose
                                              [events ctx])
                          blocks (conj blocks
                                       (binding [references/*document*
                                                 (references/document-position blocks)
                                                 references/*stream-size-known?*
                                                 (some? (references/known-stream-size blocks))
                                                 references/*used-anchors*
                                                 (used-anchor-names
                                                  (mapcat identity
                                                          (cons events groups)))]
                                         (-> node
                                             (#(stage-with-options "resolve"
                                                                   yamlscript.resolver/resolve [%1]))
                                             (#(stage-with-options "build"
                                                                   yamlscript.builder/build [%1]))
                                             (#(stage-with-options "transform"
                                                                   yamlscript.transformer/transform [%1]))
                                             (#(stage-with-options "construct"
                                                                   yamlscript.constructor/construct
                                                                   [%1 ctx]))
                                             (#(stage-with-options "print"
                                                                   yamlscript.printer/print [%1]))
                                             (#(record-document observer events %)))))]
                      (if (seq groups)
                        (recur groups ctx blocks (inc i))
                        blocks)))]
       (str/join "" blocks)))))

(defn pretty-format
  "Pretty-print generated Clojure code as separate top-level forms."
  [code]
  (->> code
    (#(str "(do " %1 "\n)\n"))
    read-string
    rest
    (map #(str (pprint/write %1 :stream nil) "\n"))
    (apply str)
    (#(str/replace %1 #"\r\n?" "\n"))))

(comment
  (compile "!ys-0:
- foo")
  )
