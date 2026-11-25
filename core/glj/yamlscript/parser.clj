;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.parser
  (:require [clojure.string :as str]))

(def shebang-ys
  #"^#!.*/env ys-(0|1)(?:\.\d+\.\d+)?\r?\n")
(def shebang-bash #"^#!.*[/ ]bash\r?\n+source +<\(")

(defn shebang-tag
  "The ys tag implied by a ys shebang line: ys-0 or ys-1."
  [yaml-string]
  (when-let [[_ major] (re-find shebang-ys yaml-string)]
    (if (= "0" major) "ys-0" "ys-1")))

(defn- mark [[line column index]]
  [(dec line) (dec column) index])

(defn- event-meta [event]
  {:< (mark (:start event))
   :> (mark (:end event))})

(defn- normalize-tag [tag]
  (when tag
    (if (and (.startsWith tag "!")
             (not (.startsWith tag "tag:")))
      (subs tag 1)
      tag)))

(defn- normalize-event [event]
  (let [kind (:event event)
        name ({"document_start" "+DOC"
               "document_end" "-DOC"
               "mapping_start" "+MAP"
               "mapping_end" "-MAP"
               "sequence_start" "+SEQ"
               "sequence_end" "-SEQ"
               "scalar" "=VAL"
               "alias" "=ALI"} kind)
        value-key ({nil :=
                    "single" :'
                    "double" :$
                    "literal" :|
                    "folded" :>} (:style event))
        normalized (cond-> {:+ name}
                     (:flow event) (assoc :flow true)
                     (:anchor event) (assoc :& (:anchor event))
                     (:tag event) (assoc :! (normalize-tag (:tag event)))
                     (= kind "scalar")
                     (assoc value-key (:value event))
                     (= kind "alias") (assoc :* (:name event)))]
    (with-meta normalized (event-meta event))))

(defn parse [yaml-string]
  (let [marker (loop [codepoint 57344]
                 (let [marker (str (char codepoint))]
                   (if (str/includes? yaml-string marker)
                     (recur (inc codepoint)) marker)))
        ;; The Go parser's alias rules predate expression references.
        ;; A private character makes their prefixes plain scalars, including
        ;; tagged flow entries. Restore it before composing the document.
        masked (str/replace yaml-string
                            #"(^|[ \t\n\[\{,:])\*([^\s])"
                            #(str (second %1) marker (nth %1 2)))
        [events error]
        (github.com:yaml:yamlscript:internal:goyamlparser.ParseYAMLScriptEvents
         masked)]
    (when error (throw error))
    (let [events (map
                  #(let [normalized
                         (reduce-kv
                          (fn [event key value]
                            (assoc event key
                                   (if (string? value)
                                     (str/replace value marker "*") value)))
                          (empty %1) %1)
                         value (:= normalized)
                         normalized
                         (if (and value
                                  (or (re-find #"^\*[A-Za-z0-9_]" value)
                                      (re-matches #"\*~[^\s,\[\]{}]*" value)))
                           (-> normalized
                               (dissoc :=)
                               (assoc :+ "=ALI" :* (subs value 1)))
                           normalized)]
                     (with-meta normalized (meta %1)))
                  (map normalize-event (rest events)))
          [first-event & rest-events] events
          shebang? (or (re-find shebang-ys yaml-string)
                       (re-find shebang-bash yaml-string))
          first-tag (:! first-event)
          shebang-ys-tag (or (shebang-tag yaml-string) "ys-0")
          first-event (if (and shebang?
                               (not (and first-tag
                                         (re-find #"^ys-\d" first-tag))))
                        (assoc first-event :! shebang-ys-tag)
                        first-event)]
      (remove nil? (cons first-event rest-events)))))

(defn parse-test-case [yaml-string]
  (remove (fn [event] (= "DOC" (subs (:+ event) 1)))
          (parse yaml-string)))
