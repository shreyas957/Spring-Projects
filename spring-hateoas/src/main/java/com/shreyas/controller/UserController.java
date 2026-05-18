package com.shreyas.controller;

import com.shreyas.UserResponse;
import com.shreyas.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class UserController {
    @Autowired
    private User user; // for demo

    @PostMapping("/addUser")
    public ResponseEntity<UserResponse> addUser() {
        UserResponse userResponse = new UserResponse(user.getUserId(), user.getName(), user.getVerifyStatus());
        Link verifyLink = WebMvcLinkBuilder.linkTo(UserController.class)
                .slash("sms-verify-finish")
                .slash(userResponse.getUserId())
                .withRel("verify")
                .withType("POST");
        userResponse.addLink(verifyLink);

        return new ResponseEntity<>(userResponse, HttpStatus.OK);
    }
}
