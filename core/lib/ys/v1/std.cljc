;; Copyright 2023-2026 Ingy dot Net
;; This code is licensed under MIT license (See License for details)

;; The ys.v1.std namespace is the YS v1 layer over yamlscript.std.
;; See yamlscript.layer. Definitions that differ in v1 go below inherit!.

(ns ys.v1.std
  (:require
   [yamlscript.layer :as layer]
   [yamlscript.std]))

(layer/inherit! 'ys.v1.std 'yamlscript.std)
