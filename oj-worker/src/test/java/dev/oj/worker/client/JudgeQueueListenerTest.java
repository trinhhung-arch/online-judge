package dev.oj.worker.client;

import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JudgeQueueListenerTest {

    @Test
    @DisplayName("★ BM-110 · tin rác trong hàng đợi (rỗng, nhị phân, số bài bịa, JSON giả, 5 MB) → chỉ là một tiếng chuông: báo đã nhận, không đọc nội dung, không trả lại hàng đợi để quay vòng mãi")
    void tin_rac_chi_la_tieng_chuong() throws IOException {
        List<String> daGoi = new ArrayList<>();
        Channel kenh = (Channel) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Channel.class},
                (proxy, ham, doiSo) -> {
                    daGoi.add(ham.getName());
                    return null;
                });
        var nghe = new JudgeQueueListener(new JudgeDoorbell());

        for (byte[] than : List.of(new byte[0], new byte[]{0, -1, 7, -128}, "999999999999999999999".getBytes(StandardCharsets.UTF_8),
                "{\"submissionId\":1,\"verdict\":\"AC\"}".getBytes(StandardCharsets.UTF_8), new byte[5 << 20])) {
            nghe.nhanChuong(new Message(than, new MessageProperties()), kenh);
        }

        assertThat(daGoi).hasSize(5).containsOnly("basicAck");
    }
}
