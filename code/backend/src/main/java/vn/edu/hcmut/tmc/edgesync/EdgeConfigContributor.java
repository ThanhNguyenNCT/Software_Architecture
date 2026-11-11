package vn.edu.hcmut.tmc.edgesync;

/**
 * Phía core: module sở hữu dữ liệu ghi phần của mình vào ảnh chụp (qr: public key; gate: kiosk;
 * identity: nhân viên bị thu hồi). Bean cài interface này gắn {@code @Profile(Profiles.CORE)}.
 */
public interface EdgeConfigContributor {

    void contribute(EdgeConfigSnapshot.Builder snapshot);
}
