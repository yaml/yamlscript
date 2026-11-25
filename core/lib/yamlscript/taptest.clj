(ns yamlscript.taptest
  (:require
   [clojure.string :as str]
   [yamlscript.util :as util]
   [yamlscript.ys :as ys]
   [yamlscript.yaml :as yaml]
   [yamlscript.global :as global]
   [yamlscript.regex :as regex]
   [yamlscript.common])
  (:refer-clojure
   :exclude [test]))

(def counter (atom 0))

(def error-map-hook
  (atom (fn [error] (Throwable->map error))))

(def command-hook
  (atom
    (fn [opts command]
      ((util/backend 'babashka.process/sh) opts command))))

(defn- error-map [error]
  (@error-map-hook error))

(defn- get-test-name [test]
  (let [name (or
               (get test "name")
               (get test "cmnd")
               (get test "code")
               "")
        name (if (and
                   (= "error" (get test "what"))
                   (get test "want"))
               (get test "want")
               name)
        name (str/replace
               (str/trim name)
               #"\n"
               (str/re-quote-replacement "\\n"))]
    name))

(defn- passed [test]
  (let
   [name (get-test-name test)
    count (deref counter)]
    (if name
      (println (str "ok " count " - " name))
      (println (str "ok " count)))))

;; TODO - Handle unexpected LazySeq values
(defn- format-value [value]
  (let  [value (with-out-str (pr value))]
    (if (re-find #"^[^\"].*\n" value)
      (str "'" value "'")
      value)))

(defn- failed [test got]
  (let
   [name (get-test-name test)
    count (deref counter)
    keys (set (keys test))
    want (if (contains? keys "want")  ;; want can be false or nil
           (get test "want")
           (or
             (get test "like")
             (get test "have")))
    want (format-value want)
    got (format-value got)
    out (str " Failed test '" name "'\n"
          "        got: "   got "\n   expected: " want)
    out (str/replace out #"(?m)^" "#  ")]
    (if name
      (println (str "not ok " count " - " name))
      (println (str "not ok " count)))
    (println out)))

(defn- check-string [value key count]
  (when-not (string? value)
    (die (str "taptest: Test " count " '" key "' key must be a string"))))

(defn- run-code [test]
  (swap! counter inc)
  (let [count (deref counter)
        code (get test "code")
        what (get test "what")
        _ (check-string code "code" count)
        mode (get test "mode")
        code (cond
               (= "data" mode) (str "!ys-0:\n" code "\n")
               (= "bare" mode) code
               :else (str "!ys-0\n" code "\n"))]
    (try (if (= "out" what)
           (with-out-str (ys/eval code))
           (ys/eval code))
         (catch Exception e
           (cond
             (= "error" what) (str/trim-newline (.getMessage e))
             (get test "form") (error-map e)
             :else (throw e))))))

(defn- load-data [test]
  (swap! counter inc)
  (let [count (deref counter)
        data (get test "data")
        what (get test "what")
        _ (check-string data "data" count)
        data (str "!ys-0:\n" data "\n")]
    (try (if (= "out" what)
           (with-out-str (ys/eval data))
           (yaml/dump (ys/eval data)))
         (catch Exception e
           (cond
             (= "error" what) (str/trim-newline (.getMessage e))
             (get test "form") (error-map e)
             :else (throw e))))))

(defn- run-cmnd [test]
  (swap! counter inc)
  (let [count (deref counter)
        cmnd (get test "cmnd")
        what (get test "what")
        _ (check-string cmnd "cmnd" count)
        opts {}
        stdi (get test "stdi")
        opts (if stdi
               (assoc opts :in stdi)
               opts)
        ret (@command-hook opts cmnd)]
    (if (get test "form")
      ret
      (case what
        "all" {"exit" (:exit ret)
               "out" (:out ret)
               "err" (:err ret)}
        "exit" (:exit ret)
        "out" (:out ret)
        "err" (:err ret)
        ""))))

(defn- get-tests [tests]
  (let [tests2 (filter #(get %1 "ONLY") tests)]
    (if (empty? tests2)
      (filter #(not (get %1 "SKIP")) tests)
      tests2)))

(defn- init-test [test]
  (swap! global/opts assoc :unordered true)
  (let [keys (set (keys test))
        what (get test "what")
        form (get test "form")]
    (when (and what form (not= what "out"))
      (die "taptest: 'what' and 'form' are mutually exclusive"))
    (cond
      (contains? keys "code")
      (assoc test "what" (or what "value"))
      ,
      (contains? keys "data")
      (assoc test "what" (or what "value"))
      ,
      (contains? keys "cmnd")
      (assoc test "what" (or what "out"))
      ,
      (some #{"diag" "note"} keys)
      test
      ,
      :else
      (die "taptest: Test requires one of: 'code', 'data', 'cmnd'"))))

(defn- normalize [got test]
  (let [what (get test "what")
        form (get test "form")
        mode (get test "mode")]
    (cond
      (= "data" mode) (pr-str got)
      (= "bare" mode) (pr-str got)
      form (if (fn? form)
             (form got test)
             (die "taptest: 'form' must be a function"))
      (or (= what "out") (= what "err"))
      (let [got (str/trimr got)]
        (if (empty? got)
          ""
          (str got "\n")))
      :else got)))


;;------------------------------------------------------------------------------
;; Public API functions
;;------------------------------------------------------------------------------
(defn test [tests]
  (let [tests (get-tests tests)]
    (doall
      (for [test tests]
        (let [test (init-test test)
              keys (set (keys test))
              _ (do
                  (when-let [note (get test "note")]
                    (println (str "# " note)))
                  (when-let [diag (get test "diag")]
                    (binding [*out* *err*]
                      (println (str "# " diag)))))
              got (condp #(contains? %2 %1) keys
                    "code" [(run-code test)]
                    "data" [(load-data test)]
                    "cmnd" [(run-cmnd test)]
                    nil)]
          (when got
            (let [got (first got)]
              (condp #(contains? %2 %1) keys
                "want"
                (let [got (normalize got test)
                      want (normalize (get test "want")
                             {"what" (get test "what")})]
                  (if (= got want)
                    (passed test)
                    (failed test got)))
                ,
                "like"
                (let [rgx (regex/compile (get test "like"))]
                  (if (re-find rgx got)
                    (passed test)
                    (failed test got)))
                ,
                "have"
                (if (str/includes? got (get test "have"))
                  (passed test)
                  (failed test got))
                ,
                "code"
                (let [test (assoc test "want" true)]
                  (if (= got true)
                    (passed test)
                    (failed test got)))
                "note" nil
                "diag" nil
                ,
                (die (str "taptest: Test " @counter
                       " requires one of: 'want', 'like', 'have'"))))))))))

(defn plan [n]
  (println (str "1.." n)))

(defn done
  ([n] (let [n (or n (deref counter))]
         (println (str "1.." n))))
  ([] (done nil)))

(comment
  )
