package com.freeview.tv;
/** Keep the player neutral: no shipped/auto-fetched catalog unless rights are verified in a future explicit release. */
final class AuthorizedContentPolicy4370{
 static boolean bundledCatalogAllowed(){return false;}
 static String emptyMessage(){return "Elite Vision is a player. Add a playlist from a source you are authorized to use.";}
 private AuthorizedContentPolicy4370(){}
}
