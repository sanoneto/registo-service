package com.aneto.registo_horas_service.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.io.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

/** Manual DEV process only. No automatic resume from an uncertain or rejected attempt. */
final class FreeOnly31010 {
    static final List<Integer> BASE=List.of(1,5,21,22,23,24,35,40,41,42,43,44,45,56);
    static final String QUERY="SELECT string_agg(scenario::text, ',' ORDER BY scenario) FROM coach_trial3104.attempt";
    private static final String CONTAINER="proact-coach-3105";
    private static final Path DIR=Path.of("target/trial5");
    interface Ledger { String read() throws Exception; }
    interface Output { void save(int id, Trial3104.Review review) throws Exception; }
    record Gate(String mode,long verified) {
        void check() throws IOException {
            long now=Instant.now().getEpochSecond();
            if(!"FREE_ONLY".equals(mode)||verified>now||verified<now-180||CoachGeminiPilot.AUTHORIZED_MICRO_EUR!=0)
                throw new IOException("BLOCKED");
        }
    }

    static void run(Gate gate,Trial3104 trial,Ledger ledger,IntFunction<CoachGeminiPilot.Simulator> provider,
                    Output out, Runnable pause) throws Exception {
        var expected=new ArrayList<>(BASE);
        for(int id:List.of(57,59)){
            gate.check();
            if(Grounded3109.route(id).local() || trial.remaining(expected).getFirst()!=id ||
                !String.join(",",expected.stream().map(String::valueOf).toList()).equals(ledger.read()))
                throw new IOException("LEDGER_MISMATCH");
            gate.check();
            var review=trial.simulate(id,"local",provider.apply(id));
            out.save(id,review);
            if(review.code()!=Trial3104.Code.QUARANTINE || review.quarantine().isEmpty())
                throw new IOException("STOP");
            expected.add(id);
            if(id==57)pause.run();
        }
    }

    private static String docker(String... args) throws Exception {
        var cmd=new ArrayList<>(List.of("docker","--context","desktop-linux"));
        cmd.addAll(List.of(args));
        var p=new ProcessBuilder(cmd).start();
        try {
            if(!p.waitFor(5,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException();
            return new String(p.getInputStream().readNBytes(512),java.nio.charset.StandardCharsets.US_ASCII).strip();
        }finally{if(p.isAlive())p.destroyForcibly();}
    }
    private static String port() throws Exception {
        String addr=docker("port",CONTAINER,"5432/tcp");
        if(!addr.matches("127[.]0[.]0[.]1:[0-9]{1,5}"))throw new IOException();
        return addr.substring(addr.indexOf(':')+1);
    }
    private static String snapshot(String port) throws Exception {
        if(!port.equals(port()))throw new IOException();
        return docker("exec",CONTAINER,"psql","-XqAt","-v","ON_ERROR_STOP=1","-U","postgres","-d","coach_trial",
                "-c","BEGIN READ ONLY;"+QUERY+";COMMIT");
    }

    public static void main(String[] args) {
        try { execute(args); }
        catch(Exception failure){System.err.println("STOP — verify ledger before any further authorisation");System.exit(1);}
    }
    private static void execute(String[] args) throws Exception {
        if(args.length!=4||!"AUTHORIZE_57_59".equals(args[3]))throw new IOException();
        var gate=new Gate(args[0],Long.parseLong(args[1]));
        gate.check();
        String port=port();
        var db=new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"+port+"/coach_trial?connectTimeout=4&socketTimeout=6",
                "trial_runner",Objects.requireNonNull(System.getenv("DB5")));
        var trial=new Trial3104(db);
        for(int id:List.of(57,59))
            for(String file:List.of("case-"+id+".json","usage-"+id+".json","stop-"+id+".txt"))
                if(!Files.notExists(DIR.resolve(file)))throw new IOException();
        var key=System.in.readNBytes(257);
        try(var client=CoachPilotHttps.clientBuilder().build()){
            if(key.length>256||!HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(key)).equals(args[2]))
                throw new IOException();
            run(gate,trial,()->snapshot(port),id->payload->{
                gate.check();
                var request=CoachPilotHttps.signedRequest(key.clone(),()->payload);
                long start=System.nanoTime();
                try{
                    var res=client.send(request,HttpResponse.BodyHandlers.ofInputStream());
                    try(var stream=res.body()){
                        if(res.statusCode()!=200)throw new IOException();
                        var bytes=stream.readNBytes(16385);
                        if(bytes.length>16384)throw new IOException();
                        var json=new ObjectMapper();
                        var parsed=json.readTree(bytes);
                        var meta=json.createObjectNode().put("id",id).put("ms",(System.nanoTime()-start)/1000000);
                        for(String field:List.of("promptTokenCount","candidatesTokenCount","thoughtsTokenCount","totalTokenCount"))
                            if(parsed.path("usageMetadata").path(field).isInt())meta.put(field,parsed.path("usageMetadata").get(field).intValue());
                        Files.writeString(DIR.resolve("usage-"+id+".json"),meta.toString(),StandardOpenOption.CREATE_NEW);
                        return bytes;
                    }
                }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException();}
            },(id,r)->{
                if(r.quarantine().isPresent())
                    Files.writeString(DIR.resolve("case-"+id+".json"),r.quarantine().get(),StandardOpenOption.CREATE_NEW);
                else Files.writeString(DIR.resolve("stop-"+id+".txt"),r.code().name(),StandardOpenOption.CREATE_NEW);
                System.out.println(id+" "+r.code());
            },()->{
                try{Thread.sleep(5100);}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException();}
            });
        }finally{Arrays.fill(key,(byte)0);}
    }
}
