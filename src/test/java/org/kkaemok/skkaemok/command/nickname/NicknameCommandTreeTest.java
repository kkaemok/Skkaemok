package org.kkaemok.skkaemok.command.nickname;

import com.github.retrooper.packetevents.protocol.chat.*;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.*;
import org.kkaemok.skkaemok.command.nickname.NicknameCommandTree.Needs;
import org.kkaemok.skkaemok.name.NameIndex;
import org.kkaemok.skkaemok.support.PacketTestApi;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class NicknameCommandTreeTest {
    private static final Needs NICKNAMES = new Needs(true, false, false);
    private static final Needs ALL = new Needs(true, true, true);

    @BeforeAll static void setup() { PacketTestApi.initialize(); }
    private Node root(List<Integer> children) { return new Node((byte)0,children,0,null,(Parsers.Parser)null,null,null); }
    private Node argument(String name, Parsers.Parser parser, byte flags, List<Object> properties, ResourceLocation provider) {
        return new Node(flags,List.of(),0,name,parser,properties,provider);
    }
    private static List<Node> children(List<Node> nodes, int index) { return nodes.get(index).getChildren().stream().map(nodes::get).toList(); }
    private static List<String> names(List<Node> nodes) { return nodes.stream().map(node -> node.getName().orElseThrow()).toList(); }

    /** /tp: <targets> and <destination> complete names locally next to <location>. */
    private List<Node> teleport() {
        return List.of(root(List.of(1,2,3)),
                argument("targets",Parsers.ENTITY,(byte)2,List.of((byte)0),null),
                argument("location",Parsers.VEC3,(byte)2,null,null),
                argument("destination",Parsers.ENTITY,(byte)2,List.of((byte)1),null));
    }

    @Test void viewersWhoSeeNoNicknamesReceiveTheNativeTree() {
        var source = teleport();
        assertSame(source, new NicknameCommandTree().transform(source, false, Needs.NONE));
    }

    @Test void needsFollowTheNicknamesAViewerCanSee() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var plain = new NameIndex(List.of(new NameIndex.Identity(a,"Steve","Steve",Set.of("Steve"),Component.text("Steve"),true)));
        assertEquals(Needs.NONE, Needs.of(plain));
        var hidden = new NameIndex(List.of(new NameIndex.Identity(a,"Steve","Knight",Set.of("Knight"),Component.text("Knight"),false)));
        assertEquals(Needs.NONE, Needs.of(hidden));
        var nick = new NameIndex(List.of(new NameIndex.Identity(a,"Steve","Knight",Set.of("Knight"),Component.text("Knight"),true)));
        assertEquals(NICKNAMES, Needs.of(nick));
        var both = new NameIndex(List.of(new NameIndex.Identity(a,"Steve","Sir Knight",Set.of("Sir Knight"),Component.text("x"),true),
                new NameIndex.Identity(b,"Alex","TheLegendaryPlayerOfEclipse",Set.of("TheLegendaryPlayerOfEclipse"),Component.text("x"),true)));
        assertEquals(ALL, Needs.of(both));
    }

    @Test void firstNameArgumentAsksTheServerAndItsSiblingsStopCompletingNames() {
        var result = new NicknameCommandTree().transform(teleport(), false, NICKNAMES);
        var children = children(result, 0);
        assertEquals(List.of("targets","location","destination"), names(children));
        Node targets = children.get(0);
        assertEquals(Parsers.ENTITY, targets.getParser().orElseThrow());
        assertEquals(List.of((byte)0), targets.getProperties().orElseThrow());
        assertEquals("minecraft:ask_server", targets.getSuggestionsType().orElseThrow().toString());
        assertSame(teleport().get(2).getParser().orElseThrow(), children.get(1).getParser().orElseThrow());
        Node destination = children.get(2);
        assertEquals(Parsers.SCORE_HOLDER, destination.getParser().orElseThrow());
        assertEquals(List.of((byte)0), destination.getProperties().orElseThrow());
        assertTrue(destination.getSuggestionsType().isEmpty());
        assertSame(result, new NicknameCommandTree().transform(result, false, NICKNAMES));
    }

    @Test void longAndSpacedNicknamesAddOneQuotableAliasPerNameArgument() {
        var result = new NicknameCommandTree().transform(teleport(), false, ALL);
        var children = children(result, 0);
        assertEquals(List.of("targets","targets (nickname)","location","destination","destination (nickname)"), names(children));
        assertEquals(Parsers.BRIGADIER_STRING, children.get(1).getParser().orElseThrow());
        assertEquals(List.of(1), children.get(1).getProperties().orElseThrow());
        assertEquals(Parsers.BRIGADIER_STRING, children.get(4).getParser().orElseThrow());
        assertEquals(1, children.stream().filter(child -> child.getSuggestionsType().isPresent()).count());
        var again = new NicknameCommandTree().transform(result, false, ALL);
        assertEquals(names(children), names(children(again, 0)));
    }

    @Test void existingServerProvidersDoNotCreateCompetingRequests() {
        for(String provider:List.of("minecraft:ask_server","example:provider","minecraft:post_effects")) {
            List<Node> source=List.of(root(List.of(1,2)),argument("target",Parsers.ENTITY,(byte)2,List.of((byte)1),null),
                    argument("other",Parsers.BRIGADIER_STRING,(byte)0x12,List.of(1),new ResourceLocation(provider)));
            var result=new NicknameCommandTree().transform(source,false,NICKNAMES);
            assertSame(source.get(2),result.get(2));
            var children = children(result, 0);
            assertEquals(List.of("target","other"), names(children));
            assertEquals(1,children.stream().filter(child->(child.getFlags()&Node.FLAG_CUSTOM_SUGGESTIONS)!=0).count());
            assertEquals(Parsers.SCORE_HOLDER, children.getFirst().getParser().orElseThrow());
        }
    }

    @Test void clientSideProvidersStillLeaveRoomForTheServerRequest() {
        List<Node> source=List.of(root(List.of(1,2)),argument("target",Parsers.GAME_PROFILE,(byte)2,null,null),
                argument("sound",Parsers.RESOURCE_LOCATION,(byte)0x12,null,new ResourceLocation("minecraft:available_sounds")));
        var children = children(new NicknameCommandTree().transform(source,false,NICKNAMES), 0);
        assertEquals("minecraft:ask_server", children.getFirst().getSuggestionsType().orElseThrow().toString());
        assertEquals(Parsers.GAME_PROFILE, children.getFirst().getParser().orElseThrow());
    }

    @Test void nodesWithServerSuggestionsKeepTheirParsers() {
        var source = List.of(root(List.of(1)), argument("targets", Parsers.SCORE_HOLDER, (byte) 0x12, List.of((byte) 1),
                new ResourceLocation("minecraft:ask_server")));
        assertSame(source, new NicknameCommandTree().transform(source, false, NICKNAMES));
    }

    @Test void unrelatedArgumentsAreNotRewritten() {
        var source=List.of(root(List.of(1)),argument("item",Parsers.ITEM_STACK,(byte)2,null,null));
        assertSame(source,new NicknameCommandTree().transform(source,false,ALL));
    }
}
