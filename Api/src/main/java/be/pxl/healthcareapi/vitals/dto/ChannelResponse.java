package be.pxl.healthcareapi.vitals.dto;

import be.pxl.healthcareapi.vitals.domein.waveforms.WaveformSource;

public record ChannelResponse(String channel, int sampleRate, String unit, double yMin, double yMax) {
    public static ChannelResponse from(WaveformSource source) {
        return new ChannelResponse(source.channel(), source.sampleRate(), source.unit(), source.yMin(), source.yMax());
    }
}