import re,subprocess,sys,xml.etree.ElementTree as ET
root=ET.parse(sys.argv[1]).getroot()
for node in root.iter('node'):
 if any('Synthetic Poster Movie' in (node.get(key) or '') for key in ('text','content-desc')):
  b=re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',node.get('bounds',''))
  if b:
   x1,y1,x2,y2=map(int,b.groups())
   if x2>x1 and y2>y1:
    subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)],check=True)
    sys.exit(0)
sys.exit(1)
