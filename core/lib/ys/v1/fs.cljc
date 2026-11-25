;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v1.fs namespace is the YS v1 layer over yamlscript.fs.
;; See yamlscript.layer. Definitions that differ in v1 go below inherit!.

(ns ys.v1.fs
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.fs]))

(layer/inherit! 'ys.v1.fs 'yamlscript.fs)
