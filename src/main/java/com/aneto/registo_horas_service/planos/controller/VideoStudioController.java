package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.service.*;
import com.aneto.registo_horas_service.planos.service.VideoStudioService.Stage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.List;

@RestController
@Profile({"studio-dev","studio-prod"})
@RequiredArgsConstructor
@RequestMapping("/api/v1/planos")
public class VideoStudioController {
    static final String ROOT="/exercicios/admin/video-studio";
    private final TrainingExecutionAuthorization authorization;
    private final VideoStudioService studio;

    // A grant belongs to one identified reviewer and one immutable file.
    private record Preview(String actor,long id,String sha,java.time.Instant expires) {}
    private final java.util.Map<String,Preview> previews=new java.util.concurrent.ConcurrentHashMap<>();

    private String reviewer(Authentication auth){
        return ExerciseVideoReviewAdminController.reviewer(auth,authorization);
    }
    @GetMapping(ROOT)
    public List<VideoStudioService.Item> list(Authentication auth){
        reviewer(auth);
        return studio.list();
    }
    @PostMapping(value=ROOT,consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public VideoStudioService.Item upload(@RequestParam String manifest,@RequestPart MultipartFile video,
                                           Authentication auth) throws InterruptedException {
        var actor=reviewer(auth);
        try {
            var row=StudioMedia.parse(manifest);
            return studio.upload(row,StudioMedia.validate(row,video),actor);
        } catch(IllegalArgumentException | IOException ex){
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Verifique o manifesto, o SHA-256 e o formato do MP4.");
        }
    }
    @PostMapping(value=ROOT,consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public VideoStudioService.Item uploadStream(jakarta.servlet.http.HttpServletRequest request,
                                                 Authentication auth) throws InterruptedException {
        var actor=reviewer(auth);
        try {
            var upload=StudioMedia.readUpload(request.getInputStream(),request.getContentLengthLong());
            return studio.upload(upload.row(),upload.bytes(),actor);
        } catch(IllegalArgumentException | IOException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Verifique o manifesto, o SHA-256 e o formato do MP4.");
        }
    }
    public record Decision(String preview,long revision,@NotNull Stage state,@NotBlank @Size(max=500) String reason){}
    @PostMapping(ROOT+"/{id}/{sha}")
    public VideoStudioService.Item review(@PathVariable long id,@PathVariable String sha,@Valid @RequestBody Decision request,
                                           Authentication auth){
        var actor=reviewer(auth);
        authorization.requireSpecialist(auth);
        if(request.state()==Stage.CONTENT_VERIFIED){
            var viewed=request.preview()==null ? null : previews.get(request.preview());
            if(viewed==null || !viewed.actor().equals(actor) || viewed.id()!=id || !viewed.sha().equals(sha)
                    || !viewed.expires().isAfter(java.time.Instant.now()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Reveja o vídeo antes de o confirmar.");
            previews.remove(request.preview());
        }
        return studio.decide(id,sha,request.revision(),request.state(),request.reason().strip(),actor);
    }
    private ResponseEntity<byte[]> media(byte[] data){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.valueOf("video/mp4")).body(data);
    }
    @GetMapping(ROOT+"/{id}/{sha}")
    public ResponseEntity<byte[]> preview(@PathVariable long id,@PathVariable String sha,Authentication auth){
        var actor=reviewer(auth);
        var bytes=studio.preview(id,sha);
        var now=java.time.Instant.now();
        previews.values().removeIf(p->!p.expires().isAfter(now));
        var ticket=java.util.UUID.randomUUID().toString();
        if(authorization.hasRole(auth,"ESPECIALISTA"))
            previews.put(ticket,new Preview(actor,id,sha,now.plusSeconds(1800)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Studio-Preview",ticket)
                .header("Access-Control-Expose-Headers","X-Studio-Preview")
                .contentType(MediaType.valueOf("video/mp4")).body(bytes);
    }
    @GetMapping("/studio-media/{id}/{sha}")
    public ResponseEntity<byte[]> active(@PathVariable long id,@PathVariable String sha,Authentication auth){
        authorization.requireIdentity(auth);
        return media(studio.active(id,sha));
    }
}
