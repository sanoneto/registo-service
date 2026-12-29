package com.aneto.registo_horas_service.nutrition.diary;

import org.springframework.stereotype.Component;

@Component
class SimulatedFoodProvider {
    static final String VERSION="mock-v1";
    DiaryService.Suggestion result(DiaryRequest request){
        if(!VERSION.equals(request.provider)) throw new IllegalStateException();
        return new DiaryService.Suggestion(request.id,VERSION,"incerta",173944,100,request.confirmed);
    }
}
