"""Prints why tests failed, from Gradle's reports."""
import glob, sys, xml.etree.ElementTree as ET
for f in glob.glob(sys.argv[1] + "/*.xml"):
    for c in ET.parse(f).iter("testcase"):
        for x in c.findall("failure"): print("CASE", c.get("name")); print(x.text[:2600])
