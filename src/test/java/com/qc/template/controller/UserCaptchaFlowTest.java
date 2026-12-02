package com.qc.template.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import com.qc.template.exception.GlobalExceptionHandler;
import com.qc.template.manager.CaptchaManager;
import com.qc.template.mapper.UserLoginLogMapper;
import com.qc.template.mapper.UserMapper;
import com.qc.template.model.dto.user.UserRegisterRequest;
import com.qc.template.model.entity.User;
import com.qc.template.service.CosService;
import com.qc.template.service.RegistrationEmailVerificationService;
import com.qc.template.service.UserService;
import com.qc.template.service.impl.UserServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserCaptchaFlowTest {

    @Test
    @SuppressWarnings("unchecked")
    void requiresOneTimeCaptchaFromTheSameSessionBeforeLoginOrRegistration() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        Map<String, String> answers = new ConcurrentHashMap<>();
        when(redis.opsForValue()).thenReturn(values);
        doAnswer(call -> {
            answers.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), eq(Duration.ofMinutes(3)));
        when(values.getAndDelete(anyString())).thenAnswer(call -> answers.remove((String) call.getArgument(0)));
        UserService users = mock(UserService.class);
        when(users.userRegister(any(UserRegisterRequest.class))).thenReturn(1L);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new UserController(users,
                        mock(RegistrationEmailVerificationService.class), mock(CosService.class), new CaptchaManager(redis)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        MockHttpSession session = new MockHttpSession();
        String response = mvc.perform(get("/user/captcha").session(session))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.image").value(org.hamcrest.Matchers.startsWith("data:image/png;base64,")))
                .andReturn().getResponse().getContentAsString();
        String id = new ObjectMapper().readTree(response).path("data").path("id").asText();
        String code = answers.values().iterator().next();
        String body = new ObjectMapper().writeValueAsString(Map.of(
                "userAccount", "poet", "userPassword", "pass-test", "checkPassword", "pass-test",
                "captchaId", id, "captchaCode", code.toLowerCase(java.util.Locale.ROOT)));

        mvc.perform(post("/user/login").session(new MockHttpSession()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value(40000));
        mvc.perform(post("/user/login").session(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.code").value(40000));
        verifyNoInteractions(users);
        mvc.perform(post("/user/register").session(session).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value(0));
        mvc.perform(post("/user/register").session(session).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(jsonPath("$.code").value(40000));
        verify(users).userRegister(any(UserRegisterRequest.class));
        assertTrue(answers.isEmpty());
    }

    @Test
    void successfulLoginRecordsTheConnectionIpAndDeviceBeforeOpeningTheSession() {
        UserMapper users = mock(UserMapper.class);
        UserLoginLogMapper log = mock(UserLoginLogMapper.class);
        UserServiceImpl service = new UserServiceImpl(log);
        ReflectionTestUtils.setField(service, "mapper", users);
        User user = new User();
        user.setId(12L);
        user.setUserAccount("poet");
        when(users.selectOneByQuery(any(QueryWrapper.class))).thenReturn(user);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("2001:db8::42");
        request.addHeader("X-Forwarded-For", "192.0.2.1");
        request.addHeader("User-Agent", "TestDevice/1.0");
        String oldSessionId = request.getSession().getId();

        assertEquals(12L, service.userLogin("poet", "pass-test", request).getId());

        verify(log).insertLogin(12L, "2001:db8::42", "TestDevice/1.0");
        assertNotEquals(oldSessionId, request.getSession().getId());
    }
}
