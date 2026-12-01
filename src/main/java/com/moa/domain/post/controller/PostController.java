package com.moa.domain.post.controller;

import com.moa.domain.image.service.ImageService;
import com.moa.domain.post.dto.request.PostCreateRequest;
import com.moa.domain.post.dto.request.PostUpdateRequest;
import com.moa.domain.post.dto.response.MyPostResponse;
import com.moa.domain.post.dto.response.PostCreateResponse;
import com.moa.domain.post.dto.response.PostDetailResponse;
import com.moa.domain.post.dto.response.PostStatusResponse;
import com.moa.domain.post.service.PostService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// 판매자 역할 확인은 SecurityConfig가 한다. 남의 글은 서비스에서 없는 글과 같은 404로 막는다
@RestController
public class PostController {

    private final PostService postService;
    private final ImageService imageService;

    public PostController(PostService postService, ImageService imageService) {
        this.postService = postService;
        this.imageService = imageService;
    }

    @PostMapping("/api/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostCreateResponse createPost(@AuthenticationPrincipal Long userId,
            @Valid @RequestBody PostCreateRequest request) {
        imageService.requireUploaded(request.imageKeys());
        return postService.createPost(userId, request);
    }

    @PutMapping("/api/posts/{postId}")
    public PostDetailResponse updatePost(@AuthenticationPrincipal Long userId, @PathVariable Long postId,
            @Valid @RequestBody PostUpdateRequest request) {
        imageService.requireUploaded(request.imageKeys());
        return postService.updatePost(userId, postId, request);
    }

    // DRAFT에서 OPEN으로 바뀌는 곳은 여기 하나뿐이다. 그래서 PUT 수정과 따로 둔다
    @PostMapping("/api/posts/{postId}/open")
    public PostStatusResponse openPost(@AuthenticationPrincipal Long userId, @PathVariable Long postId) {
        return postService.openPost(userId, postId);
    }

    @PostMapping("/api/posts/{postId}/close")
    public PostStatusResponse closePost(@AuthenticationPrincipal Long userId, @PathVariable Long postId) {
        return postService.closePost(userId, postId);
    }

    // 비로그인도 부른다. 그때는 principal이 Long이 아니라서 userId가 null로 들어온다
    @GetMapping("/api/posts/{postId}")
    public PostDetailResponse getPost(@AuthenticationPrincipal Long userId, @PathVariable Long postId) {
        return postService.getPost(postId, userId);
    }

    @GetMapping("/api/me/posts")
    public List<MyPostResponse> getMyPosts(@AuthenticationPrincipal Long userId) {
        return postService.getMyPosts(userId);
    }
}
