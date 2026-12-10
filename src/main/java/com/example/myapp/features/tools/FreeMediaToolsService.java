package com.example.myapp.features.tools;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.generator.AiJobService;
import com.example.myapp.features.generator.FfmpegMediaService;
import com.example.myapp.features.generator.dto.AiJobResponse;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.StitchRequest;
import com.example.myapp.features.tools.dto.FreeMediaToolsDtos.StitchResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FreeMediaToolsService {

    private final FfmpegMediaService ffmpegMediaService;
    private final AiJobService aiJobService;

    public StitchResponse stitchVideos(User user, StitchRequest req) {
        if (req == null || req.getClipUrls() == null || req.getClipUrls().size() < 2) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất 2 clip để ghép.");
        }
        List<String> cleanUrls = req.getClipUrls().stream()
                .filter(u -> u != null && !u.isBlank())
                .map(String::trim)
                .toList();
        if (cleanUrls.size() < 2) {
            throw new IllegalArgumentException("Cần ít nhất 2 URL video hợp lệ để ghép.");
        }

        String ratio = req.getAspectRatio() != null && !req.getAspectRatio().isBlank()
                ? req.getAspectRatio().trim() : "9:16";
        String stem = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        FfmpegMediaService.MixOutcome out = ffmpegMediaService.stitchClipsToFile(
                cleanUrls, ratio, req.isMuteOriginal(), stem
        );
        if (!out.success() || out.outputUrl() == null) {
            throw new IllegalStateException(
                    out.errorMessage() != null ? out.errorMessage() : "Ghép video thất bại."
            );
        }

        String jobUuid = null;
        if (req.isSaveToLibrary()) {
            AiJobResponse recorded = aiJobService.recordCompletedLocalJob(
                    user,
                    "VIDEO",
                    "free_stitch",
                    "ffmpeg-stitch",
                    "leonix-ffmpeg",
                    "Ghép " + cleanUrls.size() + " video (" + ratio + ")",
                    out.outputUrl(),
                    null,
                    BigDecimal.ZERO
            );
            if (recorded != null) {
                jobUuid = recorded.getJobUuid();
            }
        }

        return StitchResponse.builder()
                .videoUrl(out.outputUrl())
                .clipCount(cleanUrls.size())
                .jobUuid(jobUuid)
                .build();
    }
}
