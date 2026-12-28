package ch.urinet.archiv.ablage.adapter.out.s3;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;

class S3AblageObjektFehltTest {

    @Test
    void http404BedeutetFehlendesObjekt() {
        assertThat(S3Ablage.objektFehlt(fehler(404, null))).isTrue();
    }

    @Test
    void fehlercodeNoSuchKeyBedeutetFehlendesObjektAuchOhneHttp404() {
        assertThat(S3Ablage.objektFehlt(fehler(403, "NoSuchKey"))).isTrue();
    }

    @Test
    void fehlenderBucketIstKeinFehlendesObjekt() {
        assertThat(S3Ablage.objektFehlt(fehler(404, "NoSuchBucket"))).isFalse();
    }

    @Test
    void fehlendeRechteSindKeinFehlendesObjekt() {
        assertThat(S3Ablage.objektFehlt(fehler(403, "AccessDenied"))).isFalse();
    }

    private static S3Exception fehler(int status, String code) {
        var fehler = S3Exception.builder();
        fehler.statusCode(status).message("synthetischer Fehler");
        if (code != null) {
            fehler.awsErrorDetails(AwsErrorDetails.builder().errorCode(code).build());
        }
        return (S3Exception) fehler.build();
    }
}
