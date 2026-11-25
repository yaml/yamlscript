;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The yamlscript.common namespace holds small helpers shared by the compiler,
;; runtime, and module loader. The :glj reader conditional branches keep
;; it loadable on glojure, which has no java.io or ProcessHandle interop.

(ns yamlscript.common
  (:require
   #?@(:glj [] :default [[clojure.java.io :as io]])
   [clojure.string :as str]
   [yamlscript.debug]
   [yamlscript.util :as util]))

(defn cwd
  "Return the current working directory."
  []
  (System/getProperty "user.dir"))

(defn abspath
  "Return an absolute path, resolving relative paths from base."
  ([path] (abspath path (cwd)))
  ([path base]
   #?(:glj
      (let [path (if (path:filepath.IsAbs path)
                   path
                   (path:filepath.Join base path))
            [path error] (path:filepath.Abs path)]
        (if error (throw error) path))
      :default
      (if (-> path io/file .isAbsolute)
        path
        (.getAbsolutePath (io/file (abspath base) path))))))

(def ^:private atom-type (type (atom nil)))

(defn atom?
  "Return true when x is a Clojure atom."
  [x]
  (= (type x) atom-type))

(defn chop
  "Drop N trailing items from a string or sequence."
  ([S] (chop 1 S))
  ([N S]
   (let [lst (drop-last N S)]
     (if (string? S)
       (str/join "" lst)
       lst))))

(defn dirname
  "Return the parent directory of a path, or . for no parent."
  [path]
  #?(:glj
     (path:filepath.Dir path)
     :default
     (->
       path
       io/file
       .getParent
       (or "."))))

#?(:glj
   (do
     (defn get-process-handle [] nil)
     (defn get-process-info [] nil)
     (defn get-cmd-path [] nil)
     (defn get-cmd-bin [] nil)
     (defn get-cmd-args [] [])
     (defn get-cmd-pid [] nil))
   :default
   (do
     (defn get-process-handle
       "Return process handle for the current context."
       []
       (java.lang.ProcessHandle/current))

     (defn get-process-info
       "Return process info for the current context."
       []
       (-> ^java.lang.ProcessHandle (get-process-handle) .info))

     (defn get-cmd-path
       "Return cmd path for the current context."
       []
       (-> ^java.lang.ProcessHandle$Info (get-process-info) .command .get))

     (defn get-cmd-bin
       "Return cmd bin for the current context."
       []
       (-> ^String (get-cmd-path) io/file .getParent))

     (defn get-cmd-args
       "Return cmd args for the current context."
       []
       (-> ^java.lang.ProcessHandle$Info
           (get-process-info)
           .arguments
           (.orElse (into-array String []))))

     (defn get-cmd-pid
       "Return cmd pid for the current context."
       []
       (-> ^java.lang.ProcessHandle (get-process-handle) .pid))))

(defn- split-yspath [yspath separator]
  (str/split yspath (if (= separator ";") #";" #":")))

(defn get-yspath
  "Return yspath for the current context."
  [base]
  (let [separator #?(:glj (if (= runtime.GOOS "windows") ";" ":")
                     :default java.io.File/pathSeparator)
        yspath (or
                 (get (System/getenv) "YSPATH")
                 (when (re-matches #".*[\\/]NO-NAME$" base) (cwd))
                 (->
                   base
                   dirname
                   abspath))
        _ (when-not yspath
            (util/die "YSPATH environment variable not set"))]
    (split-yspath yspath separator)))

(defn re-find+
  "Reprocess find+ for YAMLScript parsing."
  [R S]
  (re-find R (str S)))

(def ^:private regex-type (type #""))

(defn regex?
  "Return true when x is a regular expression pattern."
  [x]
  (= (type x) regex-type))

(intern 'clojure.core (with-meta 'TTT {:macro true}) @#'yamlscript.debug/TTT)
(intern 'clojure.core 'YSC yamlscript.debug/YSC)
(intern 'clojure.core 'YSC0 yamlscript.debug/YSC0)
(intern 'clojure.core 'DBG yamlscript.debug/DBG)
(intern 'clojure.core 'PPP yamlscript.debug/PPP)
(intern 'clojure.core 'WWW yamlscript.debug/WWW)
(intern 'clojure.core 'XXX yamlscript.debug/XXX)
(intern 'clojure.core 'YYY yamlscript.debug/YYY)
(intern 'clojure.core 'ZZZ yamlscript.debug/ZZZ)

(comment
  )
