package com.freeview.tv;
/** One bounded set of DB hints per owned page; UI claims at most the first still-eligible candidate.
 * reserved belongs to the reader thread; claimed belongs to UI. No retries or source selection by the worker. */
final class ColdLiveHintsR192 {
 static final int LIMIT=8;
 private int reserved;
 private boolean claimed;
 boolean reserve(boolean candidate){if(!candidate||reserved>=LIMIT)return false;reserved++;return true;}
 boolean claim(boolean owned,boolean eligible){if(claimed||!owned||!eligible)return false;claimed=true;return true;}
}
