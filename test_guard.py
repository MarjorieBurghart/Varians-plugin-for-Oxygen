# SPDX-License-Identifier: Apache-2.0
import unittest
import guard as g

class Gate(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.src = g.sources()

    def test_added(self):
        for name in ("extra/edition.xml", "alignments/P.json", "other.bin", "data.zip"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                g.validate({**self.src,name:b"dummy"})

    def test_swapped(self):
        for name in ("demonstration/Deux-temoins.xml", "Quarante/A1.png", "src/Sync.java"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                g.validate({**self.src,name:b"dummy"})

    def test_nested(self):
        classes = {"varians/OxygenExtension.class":bytes.fromhex("cafebabe")}
        jar = {**classes,**{"varians/"+n:self.src[n] for n in g.CATALOGS},**{"META-INF/"+n:self.src[n] for n in g.META}}
        def package(contents):
            return {"VariansOxygen/lib/varians-oxygen.jar":g.packed(contents),
                    "VariansOxygen/plugin.xml":self.src["plugin/plugin.xml"],
                    **{"VariansOxygen/"+n:self.src[n] for n in g.META}}
        g.check_plugin(g.packed(package(jar)),self.src,classes)
        for data in (package({**jar,"varians/demo/A1.png":b"dummy"}),
                     package({**jar,"varians/Unknown.class":b"dummy"}),
                     package({**jar,"other.zip":g.packed({"private.xml":b"dummy"})}),
                     {**package(jar),"unexpected.json":b"dummy"}):
            with self.assertRaises(ValueError):
                g.check_plugin(g.packed(data),self.src,classes)


    def test_bench(self):
        for name in g.FORBIDDEN:
            for suffix in ("","$Nested"):
                with self.subTest(name=name), self.assertRaises(ValueError):
                    g.production("varians/"+name+suffix+".class",bytes.fromhex("cafebabe"))
        for token in (b"oxygen.test",b"oxygen.report",b"varians/AutoRun",b"java/awt/Robot"):
            with self.assertRaises(ValueError):
                g.production("varians/OxygenExtension.class",token)
