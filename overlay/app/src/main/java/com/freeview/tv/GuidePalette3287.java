package com.freeview.tv;
final class GuidePalette3287 {
 private static final int[][] COLORS={{0xff0b1118,0xff111923,0xff17212c,0xff293d51,0xff151f2b},{0xff292724,0xff36322e,0xff1e1c19,0xff514b44,0xff403c37},{0xff252b31,0xff303943,0xff1c232a,0xff48545f,0xff39434d},{0xff181818,0xff181818,0xff202020,0xff484848,0xff222222},{Horizon4190.BASE,Horizon4194.HEADER,0xff1a2a3e,0xff315b86,0xff142438}};
 static int color(int theme,int role){return COLORS[Math.max(0,Math.min(COLORS.length-1,theme))][role];}
}
