package com.aneto.registo_horas_service.planos.service;

import com.aneto.registo_horas_service.config.R2Config.StudioStore;
import com.aneto.registo_horas_service.planos.modelos.*;
import com.aneto.registo_horas_service.planos.repository.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import java.util.*;

@Service
@Profile({"studio-dev","studio-prod"})
@RequiredArgsConstructor
public class VideoStudioService {
    public enum Stage { PENDING_PROFESSIONAL_REVIEW, REJECTED, REGENERATE, CONTENT_VERIFIED, ROLLED_BACK }
    public record Item(long exerciseId,String name,String sha256,double duration,Stage state,long revision,String reason) {}
    private final StudioStore store;
    private final ExerciseRepository exercises;
    private final ExerciseCatalogChangeRepository journal;
    private final ExerciseVideoReviewService reviews;
    private final ExerciseVideoService cache;

    private static ResponseStatusException conflict(){
        return new ResponseStatusException(HttpStatus.CONFLICT,"O exercício ou a revisão mudou. Atualize a lista.");
    }
    private static Item item(ExerciseCatalogChange event){
        var n=event.getSnapshot();
        return new Item(event.getExerciseId(),n.get("name").asText(),n.get("sha256").asText(),
            n.get("duration").asDouble(),Stage.valueOf(n.get("stage").asText()),event.getId(),event.getDetail());
    }
    private Optional<ExerciseCatalogChange> latest(long id,String sha) {
        return journal.studioEvents(id).stream().filter(e->sha.equals(e.getSnapshot().path("sha256").asText())).findFirst();
    }
    private Item append(long id,String actor,ObjectNode snapshot,Stage state,String reason){
        return item(journal.saveAndFlush(new ExerciseCatalogChange(id,actor,"STUDIO_EVENT",reason,snapshot.put("stage",state.name()))));
    }
    @Transactional(readOnly=true)
    public List<Item> list(){
        return journal.studioEvents(null).stream().map(VideoStudioService::item)
            .sorted(Comparator.comparingLong(Item::revision).reversed()).toList();
    }
    static void putIfAbsent(StudioStore store, String key, byte[] bytes) {
        var request = software.amazon.awssdk.services.s3.model.PutObjectRequest.builder()
                .bucket(store.bucket()).key(key).contentType("video/mp4").cacheControl("private,no-store")
                .overrideConfiguration(c -> c.putHeader("If-None-Match","*")).build();
        try {
            store.client().putObject(request, RequestBody.fromBytes(bytes));
        } catch (software.amazon.awssdk.services.s3.model.S3Exception failure) {
            // A retoma ainda exige a leitura e confirmação do SHA antes de registar o evento.
            if (failure.statusCode() != 412) throw failure;
        }
    }

    private byte[] read(ObjectNode n){
        var bytes=store.client().getObjectAsBytes(r->r.bucket(store.bucket()).key(n.get("key").asText())).asByteArray();
        if(!StudioMedia.digest(bytes).equals(n.get("sha256").asText())) throw conflict();
        return bytes;
    }
    public byte[] preview(long id,String sha){
        var event=latest(id,sha).orElseThrow(VideoStudioService::conflict);
        return read((ObjectNode)event.getSnapshot());
    }
    public byte[] active(long id,String sha){
        var e=exercises.findById(id).orElseThrow(VideoStudioService::conflict);
        if(!e.getVideoUrl().equals(reference(id,sha))||reviews.status(id).state()!=ExerciseVideoReview.State.CONTENT_VERIFIED)
            throw conflict();
        return preview(id,sha);
    }
    private String reference(long id,String sha){return "/api/v1/planos/studio-media/"+id+"/"+sha;}

    @Transactional
    public Item upload(StudioMedia.Row row,byte[] bytes,String actor){
        var exercise=exercises.lockForVideoReview(row.id()).orElseThrow(VideoStudioService::conflict);
        if(exercise.isArchived()||!exercise.getName().equals(row.name()))throw conflict();
        var existing=latest(row.id(),row.sha256());
        if(existing.isPresent())return item(existing.get());
        var current=reviews.status(row.id());
        String key="review/v1/"+row.id()+"/"+row.sha256()+".mp4";
        var n=JsonNodeFactory.instance.objectNode().put("sha256",row.sha256()).put("key",key)
            .put("name",row.name()).put("duration",row.duration()).put("previous",exercise.getVideoUrl())
            .put("revision",current.revision());
        putIfAbsent(store,key,bytes);
        read(n);
        return append(row.id(),actor,n,Stage.PENDING_PROFESSIONAL_REVIEW,"Importação validada");
    }

    @Transactional
    public Item decide(long id,String sha,long revision,Stage decision,String reason,String actor){
        var exercise=exercises.lockForVideoReview(id).orElseThrow(VideoStudioService::conflict);
        var event=latest(id,sha).orElseThrow(VideoStudioService::conflict);
        var current=item(event);
        if(current.revision()!=revision||!exercise.getName().equals(current.name())||exercise.isArchived())throw conflict();
        var n=(ObjectNode)event.getSnapshot().deepCopy();
        boolean undo=decision==Stage.ROLLED_BACK;
        if(current.state()!=(undo?Stage.CONTENT_VERIFIED:Stage.PENDING_PROFESSIONAL_REVIEW))throw conflict();
        if(decision==Stage.REJECTED||decision==Stage.REGENERATE)return append(id,actor,n,decision,reason);
        if(!undo && decision!=Stage.CONTENT_VERIFIED)throw conflict();
        var status=reviews.status(id);
        var previous=n.get("previous").asText();
        var ref=reference(id,sha);
        if(!Objects.equals(exercise.getVideoUrl(),undo?ref:previous) ||
           !Objects.equals(status.revision(),n.get("revision").isNull()?null:Long.valueOf(n.get("revision").asLong())))throw conflict();
        if(!undo)read(n);
        if(exercises.updateVideoReference(id,exercise.getVideoUrl(),undo?previous:ref)!=1)throw conflict();
        if(!undo){
            var next=reviews.status(id);
            if(next.blocked())throw conflict();
            var verified=reviews.record(id,next.referenceHash(),next.revision(),ExerciseVideoReview.State.CONTENT_VERIFIED,reason,actor);
            n.put("revision",verified.revision());
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            public void afterCommit(){cache.evictCache(exercise.getName());}
        });
        return append(id,actor,n,decision,reason);
    }
}
