;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v1.io namespace is the YS v1 layer over yamlscript.io.
;; See yamlscript.layer. Definitions that differ in v1 go below inherit!.

(ns ys.v1.io
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.io]))

(layer/inherit! 'ys.v1.io 'yamlscript.io)
