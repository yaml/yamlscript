;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; Stream I/O functions owned by the ys::io public module.

(ns yamlscript.io
  (:require
   [yamlscript.global :as global])
  (:refer-clojure :exclude [print]))

(defn err [& xs]
  (binding [*out* (global/current-error)]
    (apply clojure.core/print xs)
    (flush)))

(defn out [& xs]
  (binding [*out* (global/current-output)]
    (apply clojure.core/print xs)
    (flush)))

(defn print [& xs]
  (binding [*out* (global/current-output)]
    (apply clojure.core/print xs)
    (flush)))

(defn say [& xs]
  (binding [*out* (global/current-output)]
    (apply println xs)
    (flush)))

(defn warn [& xs]
  (binding [*out* (global/current-error)]
    (apply println xs)
    (flush)))

(defn readline [reader]
  (binding [*in* reader]
    (clojure.core/read-line)))

(comment
  )
