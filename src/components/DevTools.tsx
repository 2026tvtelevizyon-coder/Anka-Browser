import React, { useState } from 'react';
import { DevToolsTab } from '../types/browser';
import { X, Terminal, Code2, Wifi, Database, ChevronRight, Play } from 'lucide-react';

interface DevToolsProps {
  currentUrl: string;
  onClose: () => void;
}

export const DevTools: React.FC<DevToolsProps> = ({ currentUrl, onClose }) => {
  const [activeTab, setActiveTab] = useState<DevToolsTab>('console');
  const [consoleInput, setConsoleInput] = useState('');
  const [logs, setLogs] = useState<Array<{ type: 'log' | 'info' | 'warn' | 'error'; text: string }>>([
    { type: 'info', text: 'Anka DevTools v128.0 initialized.' },
    { type: 'log', text: `Document loaded: ${currentUrl}` },
    { type: 'info', text: 'JIT Compiler: V8 TurboFan optimization active.' },
    { type: 'info', text: 'Blink Layout Engine: 60fps render thread stable.' },
  ]);

  const handleConsoleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!consoleInput.trim()) return;
    const input = consoleInput.trim();
    let result = '';
    try {
      if (input === 'navigator.userAgent') {
        result = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 AnkaBrowser/1.0';
      } else if (input === 'window.location.href') {
        result = currentUrl;
      } else if (input.startsWith('alert(')) {
        result = 'undefined [Alert triggered in Anka sandbox]';
      } else {
        result = String(eval(input));
      }
    } catch (err: any) {
      setLogs((prev) => [...prev, { type: 'error', text: `${input} -> Uncaught: ${err.message}` }]);
      setConsoleInput('');
      return;
    }

    setLogs((prev) => [
      ...prev,
      { type: 'log', text: `> ${input}` },
      { type: 'info', text: `< ${result}` },
    ]);
    setConsoleInput('');
  };

  return (
    <div className="h-64 border-t flex flex-col bg-[#202124] text-[#E8EAED] font-mono text-xs select-none shadow-2xl z-30">
      {/* DevTools Top Tab Bar */}
      <div className="flex items-center justify-between border-b border-[#3C4043] bg-[#292A2D] px-2 h-8 shrink-0">
        <div className="flex items-center gap-1">
          <button
            onClick={() => setActiveTab('elements')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs rounded transition-colors ${
              activeTab === 'elements' ? 'bg-[#35363A] text-[#8AB4F8] font-semibold' : 'text-[#9AA0A6] hover:text-[#E8EAED]'
            }`}
          >
            <Code2 size={13} />
            <span>Elements</span>
          </button>
          <button
            onClick={() => setActiveTab('console')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs rounded transition-colors ${
              activeTab === 'console' ? 'bg-[#35363A] text-[#8AB4F8] font-semibold' : 'text-[#9AA0A6] hover:text-[#E8EAED]'
            }`}
          >
            <Terminal size={13} />
            <span>Console</span>
            <span className="w-4 h-4 rounded-full bg-blue-600/30 text-blue-400 text-[10px] flex items-center justify-center">
              {logs.length}
            </span>
          </button>
          <button
            onClick={() => setActiveTab('network')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs rounded transition-colors ${
              activeTab === 'network' ? 'bg-[#35363A] text-[#8AB4F8] font-semibold' : 'text-[#9AA0A6] hover:text-[#E8EAED]'
            }`}
          >
            <Wifi size={13} />
            <span>Network</span>
          </button>
          <button
            onClick={() => setActiveTab('application')}
            className={`flex items-center gap-1.5 px-3 py-1 text-xs rounded transition-colors ${
              activeTab === 'application' ? 'bg-[#35363A] text-[#8AB4F8] font-semibold' : 'text-[#9AA0A6] hover:text-[#E8EAED]'
            }`}
          >
            <Database size={13} />
            <span>Application</span>
          </button>
        </div>

        <button
          onClick={onClose}
          className="p-1 rounded hover:bg-white/10 text-[#9AA0A6] hover:text-white"
          title="Geliştirici araçlarını kapat"
        >
          <X size={14} />
        </button>
      </div>

      {/* DevTools Body */}
      <div className="flex-1 overflow-y-auto p-3 text-[11px] leading-relaxed">
        {activeTab === 'console' && (
          <div className="flex flex-col h-full justify-between">
            <div className="space-y-1 overflow-y-auto">
              {logs.map((log, index) => (
                <div
                  key={index}
                  className={`flex items-start gap-2 py-0.5 border-b border-[#2B2B2B] ${
                    log.type === 'error'
                      ? 'text-red-400 bg-red-950/20 px-1'
                      : log.type === 'warn'
                      ? 'text-amber-400'
                      : log.type === 'info'
                      ? 'text-[#8AB4F8]'
                      : 'text-neutral-300'
                  }`}
                >
                  <ChevronRight size={12} className="shrink-0 mt-0.5 opacity-50" />
                  <span className="font-mono break-all">{log.text}</span>
                </div>
              ))}
            </div>

            <form onSubmit={handleConsoleSubmit} className="flex items-center gap-2 pt-2 border-t border-[#3C4043] mt-2">
              <span className="text-[#8AB4F8] font-bold">{'>'}</span>
              <input
                type="text"
                value={consoleInput}
                onChange={(e) => setConsoleInput(e.target.value)}
                placeholder="JavaScript ifadesi yazın (örn: 2 + 2 veya navigator.userAgent)"
                className="w-full bg-transparent outline-none text-[#E8EAED] placeholder:text-neutral-500 font-mono"
              />
            </form>
          </div>
        )}

        {activeTab === 'elements' && (
          <div className="space-y-1 text-neutral-300 font-mono">
            <div className="text-neutral-500">{'<!DOCTYPE html>'}</div>
            <div>
              <span className="text-[#F28B82]">{'<html'}</span> <span className="text-[#8AB4F8]">{'lang='}</span><span className="text-[#CE9178]">"tr"</span><span className="text-[#F28B82]">{'>'}</span>
            </div>
            <div className="pl-4">
              <span className="text-[#F28B82]">{'<head>'}</span>
              <div className="pl-4 text-neutral-400">
                {'<title>Anka Browser</title>'}
                <br />
                {'<meta name="viewport" content="width=device-width" />'}
              </div>
              <span className="text-[#F28B82]">{'</head>'}</span>
            </div>
            <div className="pl-4">
              <span className="text-[#F28B82]">{'<body'}</span> <span className="text-[#8AB4F8]">{'class='}</span><span className="text-[#CE9178]">"anka-browser-viewport"</span><span className="text-[#F28B82]">{'>'}</span>
              <div className="pl-4 text-emerald-400">
                {'<div id="root">... 14 child nodes rendered</div>'}
              </div>
              <span className="text-[#F28B82]">{'</body>'}</span>
            </div>
            <div><span className="text-[#F28B82]">{'</html>'}</span></div>
          </div>
        )}

        {activeTab === 'network' && (
          <table className="w-full text-left font-mono">
            <thead>
              <tr className="border-b border-[#3C4043] text-neutral-400 text-[10px]">
                <th className="pb-1">Name</th>
                <th className="pb-1">Status</th>
                <th className="pb-1">Type</th>
                <th className="pb-1">Size</th>
                <th className="pb-1">Time</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#2B2B2B]">
              <tr>
                <td className="py-1 text-[#8AB4F8]">{currentUrl.split('/')[2] || 'document'}</td>
                <td className="text-emerald-400">200</td>
                <td>document</td>
                <td>18.4 kB</td>
                <td>32 ms</td>
              </tr>
              <tr>
                <td className="py-1 text-[#8AB4F8]">anka-core.css</td>
                <td className="text-emerald-400">200</td>
                <td>stylesheet</td>
                <td>4.2 kB</td>
                <td>12 ms</td>
              </tr>
              <tr>
                <td className="py-1 text-[#8AB4F8]">bundle.esm.js</td>
                <td className="text-emerald-400">200</td>
                <td>script</td>
                <td>64.1 kB</td>
                <td>48 ms</td>
              </tr>
            </tbody>
          </table>
        )}

        {activeTab === 'application' && (
          <div className="space-y-3">
            <div className="font-semibold text-neutral-300">Storage & Cookies</div>
            <div className="grid grid-cols-2 gap-4">
              <div className="p-3 bg-[#292A2D] rounded border border-[#3C4043]">
                <div className="text-neutral-400 mb-1">Local Storage</div>
                <div className="text-[#8AB4F8]">anka_browser_state (12 items)</div>
              </div>
              <div className="p-3 bg-[#292A2D] rounded border border-[#3C4043]">
                <div className="text-neutral-400 mb-1">Session Storage</div>
                <div className="text-emerald-400">Active session: secure TLS 1.3</div>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
