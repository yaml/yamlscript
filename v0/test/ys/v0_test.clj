;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns ys.v0-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [ys.v0]
   [yamlscript.ys :as ys]
   [yamlscript.manifest :as manifest]
   [yamlscript.v0.manifest :as v0-manifest]))

;; Symbols the compiler emits that must resolve after (ys.v0/init)
(def compiled-output-syms
  '[+++ +++* % +concat +def +merge
    _& _* _**
    add+ sub+ mul+ div+ pow rng sum
    say die print condf stream
    eq ne gt ge lt le or? and?
    each value call q qw omap
    +map +filter +apply ++map
    to-num to-str to-vec get+
    DBG PPP WWW XXX
    load require use])

(deftest umbrella-imports
  (doseq [spelling ['v0 'ys.v0]]
    (let [scratch (create-ns (gensym "umbrella-test-"))]
      (try
        (binding [*ns* scratch]
          (refer-clojure)
          (ys.v0/init)
          (ys/+use scratch [spelling])
          (ys/+use scratch [spelling])
          (is (= "{}" (eval '(json/dump {}))))
          (is (= "OK" (eval '(str/upper-case "ok")))))
        (finally (remove-ns (ns-name scratch))))))
  (let [scratch (create-ns (gensym "umbrella-aliases-"))]
    (try
      (binding [*ns* scratch]
        (refer-clojure)
        (ys.v0/init)
        (alias 'json 'clojure.string)
        (ys/+use scratch '[v0])
        (is (= "OK" (eval '(json/upper-case "ok")))))
      (finally (remove-ns (ns-name scratch)))))
  (doseq [allowed [#{} '#{ys.json}]]
    (let [scratch (create-ns (gensym "umbrella-limited-"))]
      (try
        (binding [*ns* scratch]
          (refer-clojure)
          (ys.v0/init)
          (with-redefs [ys/configured-modules (constantly allowed)]
            (ys/+use scratch '[v0])
            (is (= (contains? allowed 'ys.json)
                  (contains? (ns-aliases scratch) 'json)))))
        (finally (remove-ns (ns-name scratch)))))))

(deftest init-in-fresh-namespace
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v0-test.scratch)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v0/init))

    (testing "init produces no replace warnings"
      (is (= "" (str err))))

    (testing "compiled-output symbols resolve"
      (doseq [sym compiled-output-syms]
        (is (some? (ns-resolve scratch sym))
          (str "symbol resolves: " sym))))

    (testing "every manifest export resolves"
      (doseq [sym (manifest/exported-syms (:refers v0-manifest/config))]
        (is (some? (ns-resolve scratch sym))
          (str "manifest export resolves: " sym))))

    (testing "runtime vars are bound"
      (doseq [sym (:runtime-vars v0-manifest/config)]
        (is (some? (ns-resolve scratch sym))
          (str "runtime var resolves: " sym)))
      (is (map? @(ns-resolve scratch 'ENV)))
      (is (string? @(ns-resolve scratch 'CWD)))
      (is (= ys.v0/VERSION @(ns-resolve scratch 'VERSION))))

    (testing "public modules are not aliased"
      (doseq [module (keys (:modules v0-manifest/config))]
        (is (nil? (get (ns-aliases scratch) module))
          (str "module requires import: " module))))))

(deftest uses-public-modules
  (let [scratch (create-ns 'ys.v0-test.use-scratch)]
    (binding [*ns* scratch]
      (refer-clojure)
      (ys.v0/init)
      (is (thrown? Exception
            (eval '(ys.str/upper-case "before"))))
      (is (thrown? Exception
            (eval '(str/upper-case "before"))))
      (eval '(use (ys.str)))
      (is (= "PLAIN" (eval '(ys.str/upper-case "plain"))))
      (is (thrown? Exception
            (eval '(str/upper-case "plain"))))
      (eval '(use (ys.fs :as fs)
               (ys.pprint :as pprint)
               (ys.set :as set)))
      (is (string? (eval '(fs/cwd))))
      (is (= "{:answer 42}"
            (eval '(pprint/write {:answer 42} :stream nil))))
      (is (= #{1} (eval '(set/intersection #{1 2} #{1 3}))))))
  (let [scratch (create-ns 'ys.v0-test.use-options-scratch)]
    (binding [*ns* scratch]
      (refer-clojure)
      (ys.v0/init)
      (eval '(use (ys.str :get lower-case/downcase)))
      (is (= "mixed" (eval '(downcase "MIXED"))))
      (is (nil? (ns-resolve scratch 'upper-case))))))

(deftest init-preserves-core-require
  (let [scratch (create-ns 'ys.v0-test.retired-require-scratch)]
    (binding [*ns* scratch]
      (refer-clojure)
      (ys.v0/init)
      (is (= #'clojure.core/require (ns-resolve scratch 'require))))))

(deftest init-is-a-no-op-under-native-yamlscript
  (let [runtime-ns (create-ns 'yamlscript.glojure-runtime)
        scratch (create-ns 'ys.v0-test.native-runtime-scratch)]
    (try
      (intern runtime-ns 'use identity)
      (binding [*ns* scratch]
        (refer-clojure)
        (ns-unmap scratch 'use)
        (intern scratch 'use :native-use)
        (ys.v0/init)
        (is (= :native-use @(ns-resolve scratch 'use)))
        (is (nil? (ns-resolve scratch 'say))))
      (finally
        (remove-ns (ns-name scratch))
        (remove-ns (ns-name runtime-ns))))))

(deftest init-twice-is-idempotent
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v0-test.scratch2)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v0/init)
      (ys.v0/init))
    (is (= "" (str err)))))

(deftest version-skew-warning
  (let [err (java.io.StringWriter.)
        scratch (create-ns 'ys.v0-test.scratch3)]
    (binding [*err* err
              *ns* scratch]
      (refer-clojure)
      (ys.v0/init {:v "0.0.1"}))
    (is (re-find #"WARNING: code compiled by ys 0\.0\.1" (str err)))))
