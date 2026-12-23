package com.example.learning.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 上传文件不再通过静态资源处理器公开映射；受控下载由 ProtectedFileController 负责。
 */
@Configuration
public class StaticConfig implements WebMvcConfigurer {

}
