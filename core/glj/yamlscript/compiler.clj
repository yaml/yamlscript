;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.compiler
  (:require
   [clojure.string :as str]
   [yamlscript.builder :as builder]
   [yamlscript.composer]
   [yamlscript.constructor]
   [yamlscript.engine :as engine]
   [yamlscript.parser]
   [yamlscript.printer]
   [yamlscript.references :as references]
   [yamlscript.resolver]
   [yamlscript.transformer]
   [yamlscript.module.pprint :as pprint]
   [yamlscript.pprint :as printer])
  (:refer-clojure :exclude [compile]))

(defn parse-events-to-groups [events]
  (->> events
    (reduce
      (fn [groups event]
        (if (= (:+ event) "+DOC")
          (conj groups [event])
          (update groups (dec (count groups)) conj event)))
      [[]])
    (map #(remove (fn [event] (= "DOC" (subs (:+ event) 1))) %))))

(defn- compile-events [events stage observer]
  (binding [references/*anchors* (atom {})]
    (let [groups (parse-events-to-groups events)
          group-count (count groups)
          context {:first nil :last nil :init nil}]
      (loop [[events & remaining] groups
             context context
             blocks []
             index 1]
        (let [context (assoc context
                             :first (= index 1)
                             :last (>= index group-count))
              [node context] (stage "compose"
                                    yamlscript.composer/compose
                                    [events context])
              node (stage "resolve" yamlscript.resolver/resolve [node])
              node (stage "build" yamlscript.builder/build [node])
              node (binding [references/*document*
                             (references/document-position blocks)
                             references/*stream-size-known?*
                             (some? (references/known-stream-size blocks))
                             references/*used-anchors*
                             (set (mapcat
                                   (fn [event]
                                     (concat (when (:* event) [(:* event)])
                                             (map second
                                                  (re-seq
                                                   references/re-anchor
                                                   (or (:= event)
                                                       (when (:* event)
                                                         (str "*" (:* event)))
                                                       "")))))
                                   (mapcat identity
                                           (cons events remaining))))]
                     (stage "transform"
                            yamlscript.transformer/transform [node]))
              node (stage "construct" yamlscript.constructor/construct
                          [node context])
              block (stage "print" yamlscript.printer/print [node])
              _ (when observer
                  (observer {:code block
                             :source-line (or (first (:< (meta (first events)))) 0)}))
              blocks (conj blocks block)]
          (if (seq remaining)
            (recur remaining context blocks (inc index))
            (str/join "" blocks)))))))

(defn compile
  ([yamlscript-string] (compile yamlscript-string nil))
  ([yamlscript-string observer]
   (reset! engine/build-xstr builder/build-xstr)
   (compile-events
    (yamlscript.parser/parse yamlscript-string)
    (fn [_stage-name stage-fn input-args]
      (apply stage-fn input-args))
    observer)))

(defn with-pane-width [width render]
  (when-not (re-matches #"[1-9][0-9]{0,8}" width)
    (throw (ex-info "Invalid TUI pane width" {})))
  (binding [printer/*right-margin* (read-string width)]
    (render)))

(defn observe-stage [source selected]
  (reset! engine/build-xstr builder/build-xstr)
  (let [observe (fn [stage f args]
                  (let [value (apply f args)]
                    (when (= stage selected) (pprint/pp value))
                    value))]
    (compile-events (observe "parse" yamlscript.parser/parse [source])
                    observe nil)))

(defn stage-with-options [stage-name stage-fn input-args]
  (let [start (time.Now)
        value (apply stage-fn input-args)
        elapsed (/ (double (.Nanoseconds (time.Since start))) 1000000.0)]
    (when (get-in @yamlscript.engine/opts [:debug-stage stage-name])
      (println (fmt.Sprintf "*** %-9s *** %.6f ms" stage-name elapsed))
      (println)
      (pprint/pp value)
      (println))
    value))

(defn compile-with-options
  ([yamlscript-string] (compile-with-options yamlscript-string nil))
  ([yamlscript-string observer]
   (reset! engine/build-xstr builder/build-xstr)
   (let [events (stage-with-options
                 "parse"
                 yamlscript.parser/parse
                 [yamlscript-string])]
     (compile-events events stage-with-options observer))))

(defn pretty-format [code]
  (->> (read-string (str "(do " code "\n)\n"))
    rest
    (map #(str (pprint/write %1 :stream nil) "\n"))
    (apply str)
    (#(str/replace %1 #"\r\n?" "\n"))))
