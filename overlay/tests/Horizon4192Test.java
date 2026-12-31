package com.freeview.tv;
public class Horizon4192Test {public static void main(String[] args){
 assert Horizon4190.programInset(100,1)==1;
 assert Horizon4190.programInset(10,1)==0;
 assert Horizon4190.programInset(23,2)==0;
 assert Horizon4190.programInset(24,2)==2;
 assert Horizon4190.programEdge(false)==0xff6985a2;
 assert Horizon4190.programEdge(true)==0xffd5e8ff;
 assert Horizon4190.programEdge(false)!=Horizon4190.programEdge(true);
 assert Horizon4190.selected(true)!=Horizon4190.selected(false);
 System.out.println("Horizon bordered program policy passed");
}}
