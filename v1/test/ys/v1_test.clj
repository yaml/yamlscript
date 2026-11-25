;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns ys.v1-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [clojure.string :as str]
   [ys.v1]))

;; A few of the symbols the compiler emits that must resolve after
;; (ys.v1/init). The full list is checked by v0/test/ys/v0_test.clj.
(def compiled-output-syms
  '[+++ say die condf each add+ to-str load use])

(deftest init-in-fresh-namespace
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v1-test.scratch)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v1/init))

    (testing "init produces no replace warnings"
      (is (= "" (str err))))

    (testing "compiled-output symbols resolve"
      (doseq [sym compiled-output-syms]
        (is (some? (ns-resolve scratch sym))
          (str "symbol resolves: " sym))))

    (testing "VERSION is the v1 version"
      (is (= ys.v1/VERSION @(ns-resolve scratch 'VERSION)))
      (is (str/starts-with? ys.v1/VERSION "1.")))))

(deftest init-twice-is-idempotent
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v1-test.scratch2)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v1/init)
      (ys.v1/init))
    (is (= "" (str err)))))

(deftest version-skew-warning
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v1-test.scratch3)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v1/init {:v "1.0.0-alpha.99"}))
    (is (re-find #"WARNING: code compiled by ys 1\.0\.0-alpha\.99 .*ys\.v1"
          (str err)))))

(deftest umbrella-import
  (let [scratch (create-ns 'ys.v1-test.use-scratch)]
    (binding [*ns* scratch]
      (refer-clojure)
      (ys.v1/init)
      (testing "init adds the core alias"
        (is (= (find-ns 'clojure.core) (get (ns-aliases scratch) 'core)))
        (is (= "a-b" (eval '(core/str "a" "-" "b")))))
      (testing "the v1 umbrella import aliases only std, str and math"
        (is (nil? (get (ns-aliases scratch) 'str)))
        (eval '(use v1))
        (is (= (find-ns 'ys.v1.std) (get (ns-aliases scratch) 'std)))
        (is (= (find-ns 'clojure.string) (get (ns-aliases scratch) 'str)))
        (is (= (find-ns 'clojure.math) (get (ns-aliases scratch) 'math)))
        (is (nil? (get (ns-aliases scratch) 'json)))
        (is (= "OK" (eval '(str/upper-case "ok")))))
      (testing "other public modules need their own use"
        (eval '(use json))
        (is (= (find-ns 'ys.v1.json) (get (ns-aliases scratch) 'json)))
        (is (= "{}" (eval '(json/dump {})))))
      (testing "the umbrella import takes no modifiers"
        (is (thrown-with-msg? Exception #"does not accept modifiers"
              (eval '(use v1 :all))))))))
