package com.moa.domain.image.service;

import com.moa.domain.image.dto.response.ImageUploadResponse;
import com.moa.domain.image.storage.ImageProperties;
import com.moa.domain.image.storage.ImageStorage;
import com.moa.domain.image.storage.ImageType;
import com.moa.global.error.ApiException;
import com.moa.global.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

// 이미지는 글보다 먼저 올리고 키만 받는다 (03 문서 Q-3 A). DB 트랜잭션은 쓰지 않는다
@Service
@RequiredArgsConstructor
public class ImageService {

    // UUID + 확장자. 서버가 정한 이름만 받아서 경로 조작과 추측을 막는다
    private static final Pattern IMAGE_KEY_PATTERN =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)$");

    private final ImageStorage imageStorage;
    private final ImageProperties properties;

    // 크기 확인 -> 형식 확인 -> 서버가 이름(키)을 정해 저장 -> 키와 URL 응답
    public ImageUploadResponse upload(MultipartFile file) {
        requireNotTooLarge(file);
        ImageType type = detectType(file);
        String imageKey = UUID.randomUUID() + "." + type.getExtension();
        saveToStorage(imageKey, file);
        return new ImageUploadResponse(imageKey, imageStorage.urlOf(imageKey));
    }

    // 글 저장 전에 부른다. 저장소 조회(S3라면 외부 호출)가 DB 트랜잭션 안에 들어가지 않게 하려고
    public void requireUploaded(List<String> imageKeys) {
        if (imageKeys.size() > properties.maxCountPerPost()) {
            throw new ApiException(ErrorCode.IMAGE_LIMIT_EXCEEDED);
        }
        for (String imageKey : imageKeys) {
            if (!isValidKey(imageKey) || !imageStorage.exists(imageKey)) {
                throw new ApiException(ErrorCode.IMAGE_NOT_UPLOADED);
            }
        }
    }

    public StoredImage load(String imageKey) {
        if (!isValidKey(imageKey)) {
            throw new ApiException(ErrorCode.IMAGE_NOT_FOUND);
        }
        Resource resource = imageStorage.load(imageKey)
                .orElseThrow(() -> new ApiException(ErrorCode.IMAGE_NOT_FOUND));
        return new StoredImage(resource, typeOf(imageKey).getMediaType());
    }

    private void requireNotTooLarge(MultipartFile file) {
        if (file.getSize() > properties.maxFileSize().toBytes()) {
            throw new ApiException(ErrorCode.IMAGE_TOO_LARGE);
        }
    }

    private void saveToStorage(String imageKey, MultipartFile file) {
        try (InputStream content = file.getInputStream()) {
            imageStorage.save(imageKey, content);
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 읽을 수 없음", e);
        }
    }

    // 키 끝의 확장자(jpg, png, webp)로 응답 Content-Type을 정한다
    private ImageType typeOf(String imageKey) {
        String extension = imageKey.substring(imageKey.lastIndexOf('.') + 1);
        return ImageType.fromExtension(extension)
                .orElseThrow(() -> new ApiException(ErrorCode.IMAGE_NOT_FOUND));
    }

    // 파일 앞 12바이트(매직 넘버)로 형식을 판단한다. 파일 이름과 Content-Type은 믿지 않는다
    private ImageType detectType(MultipartFile file) {
        byte[] header;
        try (InputStream content = file.getInputStream()) {
            header = content.readNBytes(ImageType.HEADER_LENGTH);
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 읽을 수 없음", e);
        }
        return ImageType.detect(header)
                .orElseThrow(() -> new ApiException(ErrorCode.IMAGE_INVALID_TYPE));
    }

    private boolean isValidKey(String imageKey) {
        return imageKey != null && IMAGE_KEY_PATTERN.matcher(imageKey).matches();
    }

    public record StoredImage(Resource resource, String mediaType) {
    }
}
