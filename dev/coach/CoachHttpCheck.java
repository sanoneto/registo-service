package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachFreeOnly.*;

final class CoachHttpCheck {
    public static void main(String[] args) throws Exception {
        checkHeaders(200,"application/json; charset=utf-8");
        for(int code:new int[]{200,302,403,429,500}){
            try{checkHeaders(code,"text/html");throw new AssertionError();}
            catch(java.io.IOException expected){
                if(!stage.equals(code==200?"CONTENT_TYPE":"HTTP_"+code)) throw new AssertionError();
            }
        }
        System.out.println("HTTP diagnostics OK");
    }
}
