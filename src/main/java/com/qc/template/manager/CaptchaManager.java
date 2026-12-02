package com.qc.template.manager;

import com.qc.template.exception.BusinessException;
import com.qc.template.exception.ErrorCode;
import com.qc.template.model.vo.CaptchaVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CaptchaManager {

    private static final Duration VALIDITY = Duration.ofMinutes(3);
    private static final String CHARACTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CODE_LENGTH = 5;
    private static final int WIDTH = 148;
    private static final int HEIGHT = 44;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;

    public CaptchaVO issue(HttpServletRequest request) {
        String id = UUID.randomUUID().toString();
        StringBuilder answer = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            answer.append(CHARACTERS.charAt(RANDOM.nextInt(CHARACTERS.length())));
        }
        String image = render(answer.toString());
        redis.opsForValue().set(key(request.getSession(), id), answer.toString(), VALIDITY);
        return new CaptchaVO(id, image);
    }

    public void verify(HttpServletRequest request, String id, String code) {
        HttpSession session = request.getSession(false);
        if (session == null || id == null || !id.matches("[0-9a-f-]{36}")) {
            throw invalidCaptcha();
        }
        String answer = redis.opsForValue().getAndDelete(key(session, id));
        if (answer == null || code == null || !answer.equals(code.strip().toUpperCase(Locale.ROOT))) {
            throw invalidCaptcha();
        }
    }

    private String key(HttpSession session, String id) {
        return "yuanjian:captcha:" + session.getId() + ":" + id;
    }

    private BusinessException invalidCaptcha() {
        return new BusinessException(ErrorCode.PARAMS_ERROR, "图形验证码错误或已过期，请换一张");
    }

    private String render(String answer) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(new Color(240, 245, 238));
            graphics.fillRect(0, 0, WIDTH, HEIGHT);
            graphics.setColor(new Color(163, 183, 166));
            for (int i = 0; i < 7; i++) {
                graphics.drawLine(RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT),
                        RANDOM.nextInt(WIDTH), RANDOM.nextInt(HEIGHT));
            }
            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
            for (int i = 0; i < answer.length(); i++) {
                int x = 12 + i * 26;
                int y = 30 + RANDOM.nextInt(6);
                double angle = (RANDOM.nextDouble() - 0.5) * 0.42;
                graphics.setColor(new Color(18 + RANDOM.nextInt(32), 45 + RANDOM.nextInt(40), 36));
                graphics.rotate(angle, x, y);
                graphics.drawString(answer.substring(i, i + 1), x, y);
                graphics.rotate(-angle, x, y);
            }
        } finally {
            graphics.dispose();
        }
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", output);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException("生成验证码图片失败", e);
        }
    }
}
