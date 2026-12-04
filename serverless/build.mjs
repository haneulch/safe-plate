import { build } from 'esbuild';

await build({
  entryPoints: ['serverless/entry.ts'], outfile: 'supabase/functions/safeplate/index.js',
  bundle: true, format: 'esm', platform: 'neutral', target: 'es2022',
  plugins: [{
    name: 'edge-runtime',
    setup(builder) {
      builder.onResolve({ filter: /^(server-only|next\/server)$/ }, ({ path }) => ({ path, namespace: 'edge' }));
      builder.onLoad({ filter: /.*/, namespace: 'edge' }, ({ path }) => ({
        contents: path === 'server-only' ? '' : 'export const NextResponse = Response;',
      }));
    },
  }],
  define: {
    'process.env.TOUR_API_KEY': 'edgeSecrets.tour',
    'process.env.MFDS_API_KEY': 'edgeSecrets.mfds',
  },
  banner: { js: 'const edgeSecrets = {tour: Deno.env.get("TOUR_API_KEY"), mfds: Deno.env.get("MFDS_API_KEY")};' },
});
