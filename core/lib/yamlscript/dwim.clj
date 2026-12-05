;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.dwim
  (:require
   [clojure.string :refer [escape replace]]
   [yamlscript.common :as common :refer [chop re-find+ regex?]])
  (:refer-clojure :exclude [replace]))


;;------------------------------------------------------------------------------
(defn- regex-to-fn [a b f]
  (let [a (if (regex? a) #(re-find+ a %1) a)]
    (f a b)))


;;------------------------------------------------------------------------------
(defn ++drop [n coll]
  (if (and (number? n) (neg? n))
    (drop-last (- n) coll)
    (drop n coll)))

(defn ++filter [a b] (regex-to-fn a b filter))

(defn ++filterv [a b] (regex-to-fn a b filterv))

(defn ++keep [a b] (regex-to-fn a b keep))

(defn ++map
  ([a b]
   (if (and (ifn? b) (or (sequential? a) (string? a)))
     (map b a)
     (map a b)))
  ([a b & xs] (apply map a b xs)))

(defn ++mapv
  ([a b]
   (if (and (ifn? b) (or (sequential? a) (string? a)))
     (mapv b a)
     (mapv a b)))
  ([a b & xs] (apply mapv a b xs)))

(defn ++remove [a b] (regex-to-fn a b remove))

(defn ++replace
  ([a b] (clojure.string/replace a b ""))
  ([a b c] (clojure.string/replace a b c)))

(defn ++take [n coll]
  (if (and (number? n) (neg? n))
    (take-last (- n) coll)
    (take n coll)))

(defn ++take-while [a b] (regex-to-fn a b take-while))


;;------------------------------------------------------------------------------
(defmacro ^:private dwim [type idfn name]
  (let [dname (symbol (str "+" name))
        pname (symbol (str "++" name))
        name (if (resolve pname) pname name)]
    (condp = type
      2.1 `(defn ~dname [x# y#]
             (if (~idfn y#)
               (~name y# x#)
               (~name x# y#)))
      2.2 `(defn ~dname [x# y#]
             (if (~idfn x#)
               (~name y# x#)
               (~name x# y#)))
      23.1 `(defn ~dname
              ([x# y#]
               (if (~idfn y#)
                 (~name y# x#)
                 (~name x# y#)))
              ([x# y# z#]
               (if (~idfn y#)
                 (~name y# x# z#)
                 (~name x# y# z#))))
      23.2 `(defn ~dname
              ([x# y#]
               (if (~idfn x#)
                 (~name y# x#)
                 (~name x# y#)))
              ([x# y# z#]
               (if (~idfn x#)
                 (~name y# x# z#)
                 (~name x# y# z#))))
      9.1 `(defn ~dname [x# y# & xs#]
             (if (~idfn y#)
               (apply ~name y# x# xs#)
               (apply ~name x# y# xs#)))
      9.2 `(defn ~dname [x# y# & xs#]
             (if (~idfn x#)
               (apply ~name y# x# xs#)
               (apply ~name x# y# xs#)))
      9.9 `(defn ~dname [x# & xs#]
             (if (~idfn x#)
               (apply ~name (concat xs# [x#]))
               (apply ~name x# xs#)))
      (die "Bad dwim  type: " type))))


;;------------------------------------------------------------------------------
(dwim 2.2 seqable? apply)
(dwim 2.2 seqable? chop)
(dwim 2.2 seqable? cons)
(dwim 2.1 seqable? contains?)
(dwim 2.2 seqable? drop)
(dwim 2.2 seqable? drop-last)
(dwim 2.2 seqable? drop-while)
(dwim 2.2 map?     escape)
(dwim 2.2 seqable? every?)
(dwim 2.2 seqable? filter)
(dwim 2.2 seqable? filterv)
(dwim 9.1 string?  format)
(dwim 2.2 seqable? group-by)
(dwim 2.2 seqable? interpose)
(dwim 2.2 seqable? keep)
(dwim 2.2 seqable? keep-indexed)
(dwim 9.2 seqable? map)
(dwim 2.2 seqable? map-indexed)
(dwim 9.2 seqable? mapcat)
(dwim 9.2 seqable? mapv)
(dwim 9.1 fn?      merge-with)
(dwim 2.2 seqable? not-any?)
(dwim 2.2 seqable? not-every?)
(dwim 23.1 seqable? nth)
(dwim 9.9 seqable? partition)
(dwim 9.9 seqable? partition-all)
(dwim 2.2 seqable? partition-by)
(dwim 9.9 seqable? partitionv)
(dwim 9.9 seqable? partitionv-all)
(dwim 2.2 seqable? pmap)
(dwim 2.2 seqable? random-sample)
(dwim 2.1 regex?   re-find)
(dwim 2.1 regex?   re-matches)
(dwim 2.1 regex?   re-seq)
(dwim 9.9 seqable? reduce)
(dwim 9.9 seqable? reduce-kv)
(dwim 9.9 seqable? reductions)
(dwim 2.2 seqable? remove)
(dwim 2.2 seqable? repeat)
(dwim 2.2 seqable? run!)
(dwim 23.2 regex?  replace)
(dwim 2.2 seqable? some)
(dwim 2.2 seqable? sort)
(dwim 9.9 seqable? sort-by)
(dwim 2.2 seqable? split-at)
(dwim 2.2 seqable? split-with)
(dwim 2.2 seqable? splitv-at)
(dwim 2.2 seqable? take)
(dwim 2.2 seqable? take-last)
(dwim 2.2 seqable? take-nth)
(dwim 2.2 seqable? take-while)

(comment
  )
