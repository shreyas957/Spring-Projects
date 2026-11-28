package com.example.batch.web.dto;

/** 202 Accepted body: the job was submitted, not finished. */
public record LaunchResponse(String jobName, String key, String state) {
}
