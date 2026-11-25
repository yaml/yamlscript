;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

(ns yamlscript.runtime-test
  (:require
   [clojure.edn :as edn]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [sci.core :as sci]
   [yamlscript.compiler :as compiler]
   [yamlscript.engine :as engine]
   [yamlscript.runtime :as runtime]
   [yamlscript.manifest :as manifest]
   [yamlscript.version :as version]
   [yamlscript.ys :as ys]
   [yamltest.core :as test]))

(defn fresh-context []
  (runtime/init-context 0))

(deftest umbrella-imports
  (doseq [spelling ["v0" "ys.v0"]]
    (let [ctx (fresh-context)]
      (is (= "{}" (sci/eval-string* ctx
                    (str "(use " spelling ") (json/dump {})"))))
      (is (= "{}" (sci/eval-string* ctx "(use v0) (json/dump {})")))
      (doseq [module (keys manifest/modules)]
        (is (some? (sci/eval-string* ctx
                     (str "(get (ns-aliases *ns*) '"
                       (subs (str module) 3) ")")))))))
  (let [ctx (fresh-context)]
    (is (= "OK" (sci/eval-string* ctx
                  "(use str :as json) (use v0) (json/upper-case \"ok\")"))))
  (let [ctx (fresh-context)]
    (is (= "{}" (sci/eval-string* ctx
                  "(use ys.json) (use v0) (json/dump {})"))))
  (doseq [allowed [#{} '#{ys.json}]]
    (with-redefs [ys/configured-modules (constantly allowed)]
      (let [ctx (fresh-context)]
        (sci/eval-string* ctx "(use v0)")
        (is (= (contains? allowed 'ys.json)
              (boolean (sci/eval-string* ctx
                         "(get (ns-aliases *ns*) 'json)"))))
        (is (thrown? Exception (sci/eval-string* ctx "(use http)"))))))
  (doseq [form ["(use v0 :all)" "(use v0 :as x)" "(use ys.v0 :none)"]]
    (is (thrown-with-msg? Exception #"does not accept modifiers"
          (sci/eval-string* (fresh-context) form)))))

(deftest per-major-contexts
  (testing "the v0 context carries the v0 track's VERSION"
    (let [ctx (fresh-context)]
      (is (str/starts-with? (sci/eval-string* ctx "VERSION") "0."))
      (is (str/starts-with? (sci/eval-string* ctx "ys.v0/VERSION") "0."))))
  (if (>= version/api-version 1)
    (let [ctx (runtime/init-context 1)
          alias? (fn [ctx alias]
                   (boolean (sci/eval-string* ctx
                              (str "(get (ns-aliases *ns*) '" alias ")"))))
          resolves? (fn [ctx sym]
                      (some? (sci/eval-string* ctx
                               (str "(resolve '" sym ")"))))]
      (testing "a v1 build has a v1 context with the v1 track's VERSION"
        (is (str/starts-with? (sci/eval-string* ctx "VERSION") "1."))
        (is (str/starts-with? (sci/eval-string* ctx "ys.v1/VERSION") "1.")))
      (testing "the v1 umbrella import aliases only std, str and math"
        (is (not (alias? ctx "str")))
        (sci/eval-string* ctx "(use v1)")
        (doseq [alias ["std" "str" "math"]]
          (is (alias? ctx alias) (str "v1 umbrella aliases " alias)))
        (doseq [alias ["json" "fs" "io" "cli"]]
          (is (not (alias? ctx alias)) (str "v1 umbrella skips " alias)))
        (is (= "OK" (sci/eval-string* ctx "(str/upper-case \"ok\")")))
        (is (thrown? Exception (sci/eval-string* ctx "(json/dump {})")))
        (is (= "{}" (sci/eval-string* ctx "(use json) (json/dump {})")))
        (is (thrown-with-msg? Exception #"does not accept modifiers"
              (sci/eval-string* (runtime/init-context 1) "(use v1 :all)"))))
      (testing "v1 starts with the core alias"
        (is (= "a-b" (sci/eval-string* (runtime/init-context 1)
                       "(core/str \"a\" \"-\" \"b\")"))))
      (testing "fully qualified clojure names still resolve in v1"
        (is (= "a,b" (sci/eval-string* ctx
                       "(clojure.string/join \",\" [\"a\" \"b\"])")))
        (is (resolves? ctx "clojure.walk/postwalk")))
      (testing "third party namespaces are gone from v1"
        (doseq [sym '[java-time/instant babashka.pods/load-pod
                      babashka.pods.sci/load-pod]]
          (is (not (resolves? ctx sym)) (str "v1 hides " sym))
          (is (resolves? (fresh-context) sym) (str "v0 keeps " sym))))
      (testing "cli is a public module in v1"
        (is (map? (sci/eval-string* ctx
                    "(use cli) (cli/parse-opts [] [])")))))
    (testing "a v0 build has no v1 context"
      (is (thrown-with-msg? Exception #"v1 is not supported by this ys"
            (runtime/init-context 1)))
      (is (thrown-with-msg? Exception #"v1 is not supported by this ys"
            (sci/eval-string* (fresh-context) "(use v1)"))))))

(deftest uses-public-modules
  (testing "public modules are absent from a new context"
    (let [ctx (fresh-context)]
      (doseq [module (keys manifest/modules)]
        (is (not (contains? (runtime/namespaces 0) module))
          (str "module is not preloaded: " module))
        (is (nil? (sci/find-ns ctx module))
          (str "module is absent: " module)))))
  (testing "every public module loads on demand"
    (let [ctx (fresh-context)]
      (doseq [module (keys manifest/modules)]
        (sci/eval-string* ctx (str "(use (" module "))"))
        (is (some? (sci/find-ns ctx module))
          (str "module is loaded: " module)))))
  (testing "plain and aliased uses load built-in modules"
    (let [ctx (fresh-context)]
      (is (thrown? Exception
            (sci/eval-string* ctx "(ys.fs/cwd)")))
      (is (thrown? Exception
            (sci/eval-string* ctx "(fs/cwd)")))
      (sci/eval-string* ctx "(use (ys.fs))")
      (is (string? (sci/eval-string* ctx "(ys.fs/cwd)")))
      (is (thrown? Exception
            (sci/eval-string* ctx "(fs/cwd)")))
      (sci/eval-string* ctx "(use (ys.str :as str))")
      (is (= "ALIAS"
            (sci/eval-string* ctx "(str/upper-case \"alias\")")))))
  (testing "short uses add matching aliases"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(use http fs ipc io)")
      (doseq [sym '[http/curl fs/read ipc/sh io/readline]]
        (is (some? (sci/eval-string* ctx (str "(resolve '" sym ")")))
          (str "short use resolves " sym)))))
  (testing "short uses with options do not add aliases"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(use http :get curl)")
      (is (some? (sci/eval-string* ctx "(resolve 'curl)")))
      (is (nil? (sci/eval-string* ctx "(resolve 'http/curl)")))))
  (testing "get, rename and exclusion options are preserved"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx
        "(use (ys.str :get lower-case/downcase))")
      (is (= "mixed"
            (sci/eval-string* ctx "(downcase \"MIXED\")")))
      (sci/eval-string* ctx
        "(use (ys.str :not lower-case))")
      (is (thrown? Exception
            (sci/eval-string* ctx "(lower-case \"missing\")")))
      (is (= "PRESENT"
            (sci/eval-string* ctx "(upper-case \"present\")"))))))

(deftest restricts-core-side-effects
  (let [ctx (fresh-context)]
    (doseq [sym manifest/hidden-core]
      (is (nil? (sci/eval-string* ctx
                  (str "(resolve 'clojure.core/" sym ")")))
        (str "core function is hidden: " sym)))
    (sci/eval-string* ctx "(use clj)")
    (doseq [sym '[compile flush line-seq load-file load-reader newline
                  pr prn printf println read-line]]
      (is (some? (sci/eval-string* ctx (str "(resolve 'clj/" sym ")")))
        (str "core function is available from ys::clj: " sym)))
    (is (nil? (sci/eval-string* ctx "(resolve 'clj/slurp)")))
    (is (nil? (sci/eval-string* ctx "(resolve 'clj/spit)")))))

(deftest reselects-standard-functions
  (testing "selection removes only automatic standard mappings"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(use std :not read write)")
      (is (nil? (sci/eval-string* ctx "(resolve 'read)")))
      (is (nil? (sci/eval-string* ctx "(resolve 'write)")))
      (is (some? (sci/eval-string* ctx "(resolve 'say)")))))
  (testing "get and all select exact standard sets"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(use std :get say)")
      (is (some? (sci/eval-string* ctx "(resolve 'say)")))
      (is (nil? (sci/eval-string* ctx "(resolve 'read)")))
      (sci/eval-string* ctx "(use std :all)")
      (is (some? (sci/eval-string* ctx "(resolve 'read)")))))
  (testing "bare std use only adds an alias"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(use std)")
      (is (some? (sci/eval-string* ctx "(resolve 'read)")))
      (is (some? (sci/eval-string* ctx "(resolve 'std/read)")))))
  (testing "selection preserves user definitions"
    (let [ctx (fresh-context)]
      (sci/eval-string* ctx "(def read :local)")
      (sci/eval-string* ctx "(use std :none)")
      (is (= :local (sci/eval-string* ctx "read"))))))

(deftest owns-stream-and-file-io
  (let [ctx (fresh-context)]
    (is (= ["one" "two" nil]
          (sci/eval-string* ctx
            (str "(with-in-str \"one\\ntwo\\n\" "
              "[(readline) (readline) (readline)])"))))
    (is (= "explicit"
          (sci/eval-string* ctx
            "(with-in-str \"explicit\\n\" (readline *in*))")))
    (sci/eval-string* ctx "(use io)")
    (is (nil? (sci/eval-string* ctx "(resolve 'io/reader)")))
    (is (some? (sci/eval-string* ctx "(resolve 'io/readline)")))
    (is (= (str "line" (System/lineSeparator))
          (sci/eval-string* ctx
            "(with-out-str (io/say \"line\"))")))
    (is (= (str "nested" (System/lineSeparator))
          (with-out-str
            (ys/eval "!ys-0\nsay: \"nested\"\n"))))))

(deftest delegates-standard-file-io
  (let [ctx (fresh-context)
        file (java.io.File/createTempFile "ys-fs-" ".txt")
        path (.getCanonicalPath file)]
    (try
      (sci/eval-string* ctx
        (str "(write " (pr-str path) " \"standard\")"))
      (sci/eval-string* ctx "(use fs)")
      (is (= "standard"
            (sci/eval-string* ctx
              (str "(fs/read " (pr-str path) ")"))))
      (sci/eval-string* ctx
        (str "(fs/write " (pr-str path) " \"module\")"))
      (is (= "module"
            (sci/eval-string* ctx
              (str "(read " (pr-str path) ")"))))
      (finally
        (.delete file)))))

(deftest raw-clojure-require-is-available
  (let [ctx (fresh-context)]
    (is (nil? (sci/eval-string* ctx "(require 'clojure.string)")))
    (is (= "ABC"
          (sci/eval-string* ctx "(clojure.string/upper-case \"abc\")")))))

(deftest evaluates-data-mode-preamble-before-data
  (let [ctx (fresh-context)
        source (str "!ys-0:\n"
                 "a =: 40\n"
                 "::use: fs json\n"
                 "::\n"
                 "  b =: a.++\n"
                 "c =: b.++\n"
                 "::use: str\n"
                 "::\n"
                 "  d =: c.++\n"
                 "answer:: d\n"
                 "file:: fs/basename('/tmp/data.json')\n"
                 "payload:: json/load('{\"ok\":true}')\n"
                 "upper:: str/upper-case('ok')\n")]
    (is (= {"answer" 43
            "file" "data.json"
            "payload" {"ok" true}
            "upper" "OK"}
          (sci/eval-string* ctx (compiler/compile source))))))

(test/load-yaml-test-files
  ["test/runtime.yaml"]
  {:pick #(test/has-keys? [:ys :eval] %1)
   :test (fn [test]
           (reset! engine/stream-anchors_ {})
           (reset! engine/doc-anchors_ {})
           (reset! engine/stream-values [])
           (-> test
             :ys
             (->> (str (when-not (:raw test) (str (test/ys-tag test) "\n"))))
             compiler/compile
             runtime/eval-string))
   :want (fn [test]
           (-> test
             :eval
             edn/read-string))})
