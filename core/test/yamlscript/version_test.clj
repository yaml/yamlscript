;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; YS is built per API version (see yamlscript.version). A v0 build
;; rejects the !ys-1 tags and a v1 build accepts them, so these tests
;; branch on the API version of the build under test (the ys.api.version
;; system property, set from the api= make variable).

(ns yamlscript.version-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [yamlscript.compiler :as compiler]
   [yamlscript.engine :as engine]
   [yamlscript.runtime :as runtime]
   [yamlscript.version :as version]
   [yamlscript.global :as global]))

(def v1-build? (>= version/api-version 1))

(defn- compile-error [ys]
  (try
    (compiler/compile ys)
    nil
    (catch Exception e
      (str/trim-newline (str (:cause (Throwable->map e)))))))

(defn- compile-twins
  "Compile the same program under a v0 and a v1 first tag."
  [v0-tag v1-tag body]
  [(compiler/compile (str v0-tag "\n" body))
   (compiler/compile (str v1-tag "\n" body))])

(deftest build-version
  (is (contains? #{0 1} version/api-version))
  (is (= version/version (version/version-of version/api-version)))
  (is (= (if v1-build? "ys-1" "ys-0") version/default-tag))
  (is (re-matches #"0\.\d+\.\d+" version/v0-version))
  (is (re-matches #"1\.\d+\.\d+(?:-alpha\.\d+)?" version/v1-version)))

(deftest stream-version
  (compiler/compile "!ys-0\nsay: 123\n")
  (is (= 0 @global/stream-version))
  (compiler/compile "#!/usr/bin/env ys-0\nsay: 123\n")
  (is (= 0 @global/stream-version))
  (compiler/compile "foo: bar\n")
  (is (nil? @global/stream-version))
  (when v1-build?
    (compiler/compile "!ys-1\nsay: 123\n")
    (is (= 1 @global/stream-version))
    (compiler/compile "!ys-1:\nfoo: bar\n")
    (is (= 1 @global/stream-version))
    (compiler/compile "#!/usr/bin/env ys-1\nsay: 123\n")
    (is (= 1 @global/stream-version))))

(deftest v0-build-rejects-v1-tags
  (when-not v1-build?
    (doseq [ys ["!ys-1\nsay: 123\n"
                "!ys-1:\nfoo: bar\n"
                "!ys-1:reverse\n- 1\n- 2\n"
                "#!/usr/bin/env ys-1\nsay: 123\n"]]
      (is (re-find #"'!ys-1:?\S*' needs a v1 build of ys"
            (str (compile-error ys)))
        (pr-str ys)))
    (testing "the first tag error lists the v0 tags only"
      (is (re-find #"'ys-0', 'ys-0:'$"
            (str (compile-error "!data\nfoo: bar\n")))))))

(defn- eval-expression-documents
  "Evaluate ys the way `ys -e` does: as one document that gets the
  stream major's umbrella import before its first expression."
  [ys]
  (reset! engine/stream-anchors_ {})
  (reset! engine/doc-anchors_ {})
  (reset! engine/stream-values [])
  (let [code (compiler/compile ys)]
    (runtime/eval-string code nil [] [{:code code :auto-use true}])))

(deftest expression-documents-get-the-umbrella-import
  (testing "a !ys-0 expression starts with (use v0)"
    (is (= "{}" (eval-expression-documents "!ys-0\n=>: json/dump({})\n"))))
  (when v1-build?
    (testing "a !ys-1 expression starts with (use v1)"
      (is (= "OK"
            (eval-expression-documents
              "!ys-1\n=>: str/upper-case('ok')\n")))
      (is (thrown? Exception
            (eval-expression-documents "!ys-1\n=>: json/dump({})\n"))))))

(deftest v1-build-accepts-v1-tags
  (when v1-build?
    (testing "a !ys-1 document compiles like a !ys-0 one (for now)"
      (doseq [[v0 v1] [(compile-twins "!ys-0" "!ys-1" "say: 123\n")
                       (compile-twins "!ys-0:" "!ys-1:"
                         "foo:: 1 + 2\nbar: [1, 2]\n")
                       (compile-twins "!ys-0:reverse" "!ys-1:reverse"
                         "- 1\n- 2\n")
                       (compile-twins "#!/usr/bin/env ys-0"
                         "#!/usr/bin/env ys-1" "say: 123\n")]]
        (is (= v0 v1))))
    (testing "a !ys-1 document evaluates"
      (reset! engine/stream-anchors_ {})
      (reset! engine/doc-anchors_ {})
      (reset! engine/stream-values [])
      (is (= 3 (-> "!ys-1\n=>: 1 + 2\n"
                 compiler/compile
                 runtime/eval-string))))
    (testing "the first tag error lists both tracks' tags"
      (is (re-find #"'ys-0', 'ys-0:', 'ys-1', 'ys-1:'$"
            (str (compile-error "!data\nfoo: bar\n")))))
    (testing "later major versions are still invalid"
      (is (re-find #"Invalid tag: '?!ys-2"
            (str (compile-error "!ys-2\nsay: 123\n")))))))

(deftest alpha-gate
  (testing "a version with a suffix is a prerelease"
    (is (version/prerelease? "1.0.0-alpha.0"))
    (is (version/prerelease? "1.0.0-rc.1"))
    (is (not (version/prerelease? "0.3.7")))
    (is (not (version/prerelease? "1.0.0"))))
  (testing "the major of a version string"
    (is (= 0 (version/major-of "0.3.7")))
    (is (= 1 (version/major-of "1.0.0-alpha.0")))
    (is (nil? (version/major-of "yes")))
    (is (nil? (version/major-of nil))))
  (testing "an alpha build runs only under its exact version"
    (is (nil? (version/alpha-gate-error "1.0.0-alpha.0" "1.0.0-alpha.0")))
    (doseq [setting [nil "" "1.0.0-alpha.1" "1.0.0" "0.3.8-alpha.0" "yes"]]
      (is (= (str "ys 1.0.0-alpha.0 is an alpha release.\n"
               "Set YS_USE_UNSTABLE_VERSION=1.0.0-alpha.0 to use it.")
            (version/alpha-gate-error "1.0.0-alpha.0" setting))
        (pr-str setting))))
  (testing "a release build refuses a stale setting of its own major"
    (is (= (str "ys 0.3.7 is not an alpha release.\n"
             "Unset YS_USE_UNSTABLE_VERSION (it is set to 0.3.8-alpha.0).")
          (version/alpha-gate-error "0.3.7" "0.3.8-alpha.0")))
    (is (= (str "ys 1.0.0 is not an alpha release.\n"
             "Unset YS_USE_UNSTABLE_VERSION (it is set to 1.0.0-alpha.0).")
          (version/alpha-gate-error "1.0.0" "1.0.0-alpha.0"))))
  (testing "a release build ignores other settings"
    (doseq [setting [nil "" "1.0.0-alpha.0" "2.0.0-alpha.0" "yes"]]
      (is (nil? (version/alpha-gate-error "0.3.7" setting))
        (pr-str setting)))
    (is (nil? (version/alpha-gate-error "1.0.0" "0.3.8-alpha.0"))))
  (testing "the no-argument form reads the build version and the env"
    (is (= (version/alpha-gate-error version/version
             (System/getenv version/unstable-version-var))
          (version/alpha-gate-error)))))
