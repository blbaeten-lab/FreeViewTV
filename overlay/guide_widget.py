import time
from PySide6.QtCore import Qt,Signal,QRectF
from PySide6.QtGui import QColor,QPainter,QPen,QFontMetrics
from PySide6.QtWidgets import QWidget,QScrollArea
from guide_text import label_lines
from timeline import TimelineCache, guide_step, current_program, adjacent_slot
from ui_policy import selection_time, guide_click_time
class GuideCanvas(QWidget):
    selected=Signal(int,str); activated=Signal(int);pick_requested=Signal(int)
    row_height=38; header=28; channel_width=210
    def __init__(self):
        super().__init__();self.picking=False;self.pick_marks={};self.color_style='Current';self.rows=[];self.logo_urls={};self.wanted_logos=set();self.logos={};self.programs={};self.segments={};self.timeline_cache=TimelineCache();self.start=0;self.end=1;self.chosen=-1;self.selected_time=None;self.follow_live=True;self.tuned=None;self.scroll_offset=0;self.setMinimumWidth(420);self.setFocusPolicy(Qt.FocusPolicy.StrongFocus)
    def set_picking(self,active,marks):
        self.picking=active;self.pick_marks=dict(marks);self.update()
    def set_logos(self, urls):
        self.logo_urls=urls;self.wanted_logos=set(urls.values());self.logos={u:p for u,p in self.logos.items() if u in self.wanted_logos};self.update()
    def set_logo(self,url,pix):
        if url in self.wanted_logos:
            self.logos[url]=pix.scaled(36,self.row_height-10,Qt.AspectRatioMode.KeepAspectRatio,Qt.TransformationMode.SmoothTransformation);self.update()
    def set_data(self,rows,programs,start,end,tuned):
        self.rows=rows;self.programs=programs;self.segments=self.timeline_cache.get(programs,(r[3] for r in rows),start,end);self.start=start;self.end=end;self.tuned=tuned;self.chosen=min(self.chosen,len(rows)-1);self.selected_time=self.cursor_time() if self.chosen>=0 else None;height=self.header+len(rows)*self.row_height
        if self.minimumHeight()!=height:self.setMinimumHeight(height)
        self.update()
    def cursor_time(self,now=None):
        """Keep a channel choice live; preserve an explicitly selected program while visible."""
        if now is None:now=int(time.time())
        if self.selected_time is None or not self.start<=self.selected_time<self.end:self.follow_live=True
        return selection_time(now,self.start,self.end,None if self.follow_live else self.selected_time)
    def set_scroll_offset(self,value):
        self.scroll_offset=value;self.update()
    def x(self,t):return self.channel_width+(self.width()-self.channel_width)*(t-self.start)/(self.end-self.start)
    def paintEvent(self,e):
        p=QPainter(self);p.fillRect(e.rect(),QColor('#181818'));now=int(time.time());fm=QFontMetrics(p.font());p.setPen(QColor('#dce4ee'))
        first=max(0,(e.rect().top()-self.header)//self.row_height);last=min(len(self.rows),(e.rect().bottom()-self.header)//self.row_height+1)
        for i in range(first,last):
            row=self.rows[i];y=self.header+i*self.row_height
            p.fillRect(0,y,self.channel_width-2,self.row_height-2,QColor('#eeeeee' if i==self.chosen else '#222222' if self.color_style=='Uniform' else '#202d3c' if self.color_style=='Classic blue' else '#303030' if row[0]==self.tuned else '#202020'));p.setPen(QColor('#161616' if i==self.chosen else '#eeeeee'))
            logo=self.logos.get(self.logo_urls.get(row[0]));logo_box=QRectF(5,y+4,36,self.row_height-10)
            if logo and not logo.isNull():
                p.drawPixmap(int(logo_box.center().x()-logo.width()/2),int(logo_box.center().y()-logo.height()/2),logo)
            title=(f'[{self.pick_marks[row[0]]}] ' if row[0] in self.pick_marks else '')+('▶ ' if row[0]==self.tuned else '')+row[1];left=46 if logo and not logo.isNull() else 6;rect=QRectF(left,y+1,self.channel_width-left-6,self.row_height-4);p.save();p.setClipRect(rect);lines=label_lines(title,int(rect.width()),min(2,max(1,int(rect.height())//fm.height())),fm.horizontalAdvance,lambda t,w:fm.elidedText(t,Qt.TextElideMode.ElideRight,w));line_y=int(rect.top()+(rect.height()-len(lines)*fm.height())/2)+fm.ascent()
            for line in lines:
                p.drawText(int(rect.left()),line_y,line);line_y+=fm.height()
            p.restore()
            for a,b,title,desc,known in self.segments.get(row[3],()):
                x=self.x(a);w=max(0,self.x(b)-x-2);r=QRectF(x,y,w,self.row_height-2);p.fillRect(r,QColor('#222222' if self.color_style=='Uniform' else ('#42566c' if known and a<=now<b else '#202d3c' if known else '#171e27') if self.color_style=='Classic blue' else '#555555' if known and a<=now<b and row[0]==self.tuned else '#484848' if known and a<=now<b else '#303030' if row[0]==self.tuned else '#222222'));p.setPen(QColor('#e8edf4'));p.drawText(r.adjusted(6,0,-4,0),Qt.AlignmentFlag.AlignVCenter,fm.elidedText(title,Qt.TextElideMode.ElideRight,max(0,int(w)-10)))
            if row[0] in self.pick_marks:
                p.setPen(QPen(QColor('#75d7ab'),2));p.drawRect(QRectF(2,y+2,self.width()-5,self.row_height-6))
            if i==self.chosen:
                p.setPen(QPen(QColor('#ffffff'),2));p.drawRect(QRectF(1,y+1,self.width()-3,self.row_height-4))
                for a,b,*_ in self.segments.get(row[3],()):
                    if self.selected_time is not None and a<=self.selected_time<b:
                        p.setPen(QPen(QColor('#b2d2f0'),2));p.drawRect(QRectF(self.x(a)+1,y+2,max(0,self.x(b)-self.x(a)-4),self.row_height-6));break
        if self.start<=now<self.end:p.setPen(QPen(QColor('#d8e0e9'),1));p.drawLine(int(self.x(now)),self.header,int(self.x(now)),self.height())
        # Paint last so the time labels remain readable while scrolling.
        h=self.scroll_offset;p.fillRect(0,h,self.width(),self.header,QColor('#181818'));p.setPen(QColor('#dce4ee'));p.drawText(12,h+23,'CHANNELS')
        for t in range(self.start,self.end,guide_step(self.width()-self.channel_width)):p.drawText(int(self.x(t))+5,h+23,time.strftime('%I:%M %p',time.localtime(t)))
    def choose(self,i,x=None,*,at=None):
        if not 0<=i<len(self.rows):return
        self.chosen=i;row=self.rows[i];desc=row[4] or ''
        self.follow_live=at is None and (x is None or x<self.channel_width)
        t=selection_time(int(time.time()),self.start,self.end,at) if x is None or x<self.channel_width else guide_click_time(self.start,self.end,x,self.channel_width,self.width());self.selected_time=t
        program=current_program(self.segments.get(row[3],()),t)
        if program:desc=program[0]+('\n'+program[1] if program[1] else '')
        self.selected.emit(i,desc);self.update()
    def mousePressEvent(self,e):
        self.setFocus(Qt.FocusReason.MouseFocusReason)
        if e.position().y()>=self.scroll_offset+self.header:
            i=int((e.position().y()-self.header)//self.row_height);self.choose(i,e.position().x())
            if self.picking and e.button()==Qt.MouseButton.LeftButton and 0<=i<len(self.rows):self.pick_requested.emit(i)
    def mouseDoubleClickEvent(self,e):
        if self.picking or e.position().y()<self.scroll_offset+self.header:return
        i=int((e.position().y()-self.header)//self.row_height)
        if 0<=i<len(self.rows):self.choose(i,e.position().x());self.activated.emit(i)
    def keyPressEvent(self,e):
        k=e.key()
        if k in (Qt.Key.Key_Up,Qt.Key.Key_Down):self.choose((self.chosen+(-1 if k==Qt.Key.Key_Up else 1))%len(self.rows) if self.rows and self.chosen>=0 else (len(self.rows)-1 if k==Qt.Key.Key_Up else 0),at=None if self.follow_live else self.selected_time);e.accept()
        elif k in (Qt.Key.Key_Left,Qt.Key.Key_Right) and 0<=self.chosen<len(self.rows):
            t=self.cursor_time();self.choose(self.chosen,at=adjacent_slot(self.segments.get(self.rows[self.chosen][3],()),t,-1 if k==Qt.Key.Key_Left else 1));e.accept()
        elif k in (Qt.Key.Key_Return,Qt.Key.Key_Enter) and self.chosen>=0:self.activated.emit(self.chosen)
        else:super().keyPressEvent(e)
