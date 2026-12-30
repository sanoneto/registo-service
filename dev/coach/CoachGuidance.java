package com.aneto.registo_horas_service.security;

import static com.aneto.registo_horas_service.security.CoachConversation.Scenario;
import static com.aneto.registo_horas_service.security.CoachIndicators.*;
import java.util.List;
import java.util.Optional;

/** Fixed projections of the pinned synthetic cases only. No account data or write access. */
final class CoachGuidance {
    private CoachGuidance() {}
    public static void main(String[] args) throws Exception {
        if(args.length<1 || args.length>2 || (args.length==2 && !"--rascunho".equals(args[1])))
            throw new IllegalArgumentException("Expected scenario and optional --rascunho");
        var scenario=Scenario.valueOf(args[0]);
        // Verify the approved source before displaying any local guidance.
        CoachConversation.inputs(java.nio.file.Files.readString(
            java.nio.file.Path.of("dev/coach/conversas-pt-PT.json")));
        var view=forCase(scenario);
        System.out.println(view.reply());
        view.preview(args.length==2).ifPresent(msg->System.out.println("Rascunho local · "+msg.draft()));
    }
    enum Specialist { TRAINER, NUTRITIONIST }
    record Suggestion(Specialist recipient,String draft) {}
    static final class Guidance {
        private final String facts;
        private final String reply;
        private final Suggestion suggestion;
        Guidance(String facts,String reply,Suggestion suggestion){
            this.facts=facts;
            this.reply=reply;
            this.suggestion=suggestion;
        }
        String facts(){return facts;}
        String reply(){return reply;}
        Optional<Suggestion> preview(boolean requested){
            return requested ? Optional.ofNullable(suggestion) : Optional.empty();
        }
    }

    static Meals meals(){return new Meals(21,18,15);}

    static String observed(Meals meals){
        return ("Esta semana, registaste %d das %d refeições previstas. Das %d registadas, %d seguiram o plano. "
            +"A adesão observada foi de %s. Ainda faltam %d registos.")
            .formatted(meals.recorded(),meals.planned(),meals.recorded(),meals.aligned(),
                meals.adherence().display(),meals.unknown());
    }

    static Guidance forCase(Scenario scenario){
        return switch(scenario){
            case REGULARIDADE -> {
                var saturday=new Rate(4,4);
                var wednesday=new Rate(1,4);
                int target=saturday.denominator()+wednesday.denominator();
                String facts="Sábado %d/%d, quarta-feira %d/%d. Objetivo do plano: %d treinos em quatro semanas."
                    .formatted(saturday.numerator(),saturday.denominator(),wednesday.numerator(),
                        wednesday.denominator(),target);
                yield new Guidance(facts,
                    "Nas últimas quatro semanas, cumpriste todos os treinos de sábado. Excelente consistência! "
                    +"À quarta-feira, as reuniões parecem dificultar o treino. Reserva um espaço na agenda e fala "
                    +"com o teu treinador para avaliarem alternativas. Que horário te daria mais margem durante a semana?",null);
            }
            case EVOLUCAO -> {
                var history=new Training(List.of(new Rate(1,3),new Rate(2,3),new Rate(2,3),new Rate(3,3)));
                var total=history.total();
                String facts="Nas últimas quatro semanas, fizeste %d de %d treinos. Na última semana, completaste mais %d treinos do que na primeira."
                    .formatted(total.numerator(),total.denominator(),history.changeInSessions());
                yield new Guidance(facts+" Assiduidade: "+total.display(),
                    facts+" A tua assiduidade melhorou. Estes registos não permitem avaliar a força. "
                    +"Vale a pena identificar o que te ajudou a cumprir o plano na última semana.",null);
            }
            case FALTAS -> {
                var missed=List.of("segunda-feira","quarta-feira");
                String next="sábado";
                yield new Guidance("Faltas confirmadas: "+missed.size()+". Próxima sessão: "+next+". Motivo desconhecido.",
                    "Dois treinos em falta não apagam o que já conseguiste. Tens um treino previsto para "+next+
                    " e não precisas de compensar os anteriores. Para percebermos como tornar a rotina mais fácil de manter, "
                    +"o que te impediu de treinar esta semana?",
                    new Suggestion(Specialist.TRAINER,"Olá! Não consegui treinar na segunda nem na quarta. Podemos falar sobre como retomar a rotina?"));
            }
            case ADESAO -> {
                var meals=meals();
                String facts="Registos %d/%d (%s). Adesão observada %d/%d (%s). Divergências %d/%d (%s). Sem informação: %d."
                    .formatted(meals.recorded(),meals.planned(),meals.coverage().display(),meals.aligned(),
                        meals.recorded(),meals.adherence().display(),meals.deviations().numerator(),
                        meals.recorded(),meals.deviations().display(),meals.unknown());
                yield new Guidance(facts,
                    observed(meals)+" Se conseguires completá-los, poderemos avaliar a semana com mais precisão. "
                    +"Houve alguma dificuldade em seguir o plano?",
                    new Suggestion(Specialist.NUTRITIONIST,"Olá! Gostaria de rever contigo os registos desta semana e esclarecer algumas dúvidas sobre o plano alimentar."));
            }
            case JOELHO -> {
                String session="treino de pernas";
                yield new Guidance("Hoje: "+session+". Dor referida no joelho, sem causa conhecida.",
                    "Lamento que te doa o joelho. Tens um "+session+" previsto para hoje. Avisa o teu treinador antes da sessão. "
                    +"Não consigo alterar a tua prescrição nem avaliar a origem da dor. Procura orientação de um profissional de saúde. "
                    +"Queres ajuda para escrever ao teu treinador?",
                    new Suggestion(Specialist.TRAINER,"Olá! Tenho dores no joelho e hoje está previsto um "+session+
                        ". Podemos falar antes da sessão?"));
            }
        };
    }
}
