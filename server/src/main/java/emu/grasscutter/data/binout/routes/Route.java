package emu.grasscutter.data.binout.routes;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.net.proto.RouteOuterClass;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@FieldDefaults(level = AccessLevel.PRIVATE)
public class Route {
    private int localId;

    // The 7.0 route dump prefixes these two with an underscore - 11,609 of the 11,632 routes use
    // "_name"/"_points" and only 23 the bare form. Bound without the alternates, every platform
    // route deserialised with a null point array, and StartPlatform threw on points.length the
    // moment a script tried to move one.
    @SerializedName(
            value = "_name",
            alternate = {"name"})
    private String name;

    private RouteType type = RouteType.Unknown;

    @SerializedName(
            value = "_points",
            alternate = {"points"})
    private RoutePoint[] points;
    private float arriveRange; // optional
    private RotType rotType; // optional
    private RotAngleType rotAngleType; // optional

    public RouteOuterClass.Route toProto() {
        val builder = RouteOuterClass.Route.newBuilder().setRouteType(type.getValue());
        if (points != null) {
            for (var routePoint : points) {
                builder.addRoutePoints(routePoint.toProto().setArriveRange(arriveRange));
            }
        }
        return builder.build();
    }
}
