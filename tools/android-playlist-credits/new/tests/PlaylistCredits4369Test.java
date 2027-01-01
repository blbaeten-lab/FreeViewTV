package com.freeview.tv;
import java.util.*;
public final class PlaylistCredits4369Test {
 static PlaylistSync4275.Attributes attrs(String s){return PlaylistSync4275.attributes("#EXTINF:-1 "+s+",Synthetic title");}
 public static void main(String[] args){
  String movie=MovieCredits4367.playlistDescription("vod","Plot",attrs("cast=\"Ada Sample, ADA SAMPLE; Ben Example\" director=\"Cora Sample\""));
  assert movie.equals("Plot\n\nCast: Ada Sample, Ben Example\n\nDirector: Cora Sample"):movie;
  String series=MovieCredits4367.playlistDescription("series","Synopsis",attrs("series-cast=\"Show Actor\" series-director=\"Show Director\" tvg-cast=\"Episode Actor\" director=\"Episode Director\""));
  assert series.equals("Synopsis\n\nCast: Show Actor\n\nDirector: Show Director\n\nEpisode cast: Episode Actor\n\nEpisode director: Episode Director"):series;
  assert MovieCredits4367.playlistDescription("live","Live synopsis",attrs("cast=\"Wrong\"")).equals("Live synopsis");
  assert MovieCredits4367.playlistDescription("series","No credits",attrs("cast=\"Unknown cast, https://bad.invalid, <bad>, username=secret\"")).equals("No credits");
  assert MovieCredits4367.playlistDescription("series","Plot",attrs("cast=\"Episode Actor\"")).equals("Plot\n\nEpisode cast: Episode Actor");
  assert MovieCredits4367.playlistDescription("vod","Plot\nCast: Original Actor",attrs("cast=\"New Actor\"")).equals("Plot\nCast: Original Actor");
  String longer="Longer provider synopsis with more detail";
  String merged=MovieCredits4367.keepPlaylistCredits(series,longer);assert merged.startsWith(longer)&&merged.contains("Cast: Show Actor")&&merged.contains("Episode cast: Episode Actor"):merged;
  String longPlot="x".repeat(22000);
  String stored=MovieCredits4367.playlistDescription("vod",longPlot,attrs("cast=\"Long Plot Actor\""));
  assert MovieCredits4367.keepPlaylistCredits(stored,longPlot.substring(0,8000)).contains("Cast: Long Plot Actor");
  MovieCredits4367 provider=MovieCredits4367.parse(MovieCredits4367Test.R,MovieCredits4367Test.data("cast","Provider Actor","director","Provider Director"),null,null,"42",true);
  assert provider.displayExcluding(series).isEmpty();
  assert provider.displayExcluding("Episode cast: Episode Actor").equals("Cast: Provider Actor\nDirector: Provider Director");
  assert provider.displayExcluding("Cast: Existing Actor").equals("Director: Provider Director");
  System.out.println("11 explicit Android M3U credit cases: scope, missing/unsafe, duplicates, retained synopsis, provider merge passed");
 }
}
